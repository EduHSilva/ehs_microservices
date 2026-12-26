// Package entitlements is the internal client for the payments service
// entitlement contract. Lookups never fail the caller: on any error the client
// returns the last known value while it is within the stale window, otherwise
// the FREE plan.
package entitlements

import (
	"container/list"
	"encoding/json"
	"fmt"
	"health/config"
	"io"
	"net/http"
	"net/url"
	"os"
	"strings"
	"sync"
	"time"
)

const (
	internalTokenHeader = "X-Internal-Token"
	maxResponseBytes    = 1 << 20

	AppFitness = "FITNESS"

	PlanFree = "FREE"
	PlanPay  = "PAY"

	FeatureUnlimitedStudents = "unlimitedStudents"
	FeatureUnlimitedLibrary  = "unlimitedLibrary"

	LimitActiveStudents   = "activeStudents"
	LimitWorkoutTemplates = "workoutTemplates"
	LimitMealTemplates    = "mealTemplates"

	FreeActiveStudentsLimit   = 10
	FreeWorkoutTemplatesLimit = 5
	FreeMealTemplatesLimit    = 5

	defaultTimeout    = 3 * time.Second
	defaultCacheTTL   = 60 * time.Second
	defaultStaleTTL   = 24 * time.Hour
	defaultMaxEntries = 10000
)

// FitnessPlan is the FITNESS entitlement normalized for the gates.
type FitnessPlan struct {
	Plan              string
	UnlimitedStudents bool
	UnlimitedLibrary  bool
	ActiveStudents    *int
	WorkoutTemplates  *int
	MealTemplates     *int
}

// FreeFitnessPlan is the safe default: 10 active students and 5 templates of
// each kind.
func FreeFitnessPlan() FitnessPlan {
	students := FreeActiveStudentsLimit
	workouts := FreeWorkoutTemplatesLimit
	meals := FreeMealTemplatesLimit
	return FitnessPlan{
		Plan:             PlanFree,
		ActiveStudents:   &students,
		WorkoutTemplates: &workouts,
		MealTemplates:    &meals,
	}
}

// Config controls the internal client. An empty BaseURL or Token disables the
// integration: the client answers FREE without any network call.
type Config struct {
	BaseURL    string
	Token      string
	Timeout    time.Duration
	CacheTTL   time.Duration
	StaleTTL   time.Duration
	MaxEntries int
}

// ConfigFromEnv builds the configuration from the service environment.
func ConfigFromEnv() Config {
	return Config{
		BaseURL:    config.PaymentsServiceURL(),
		Token:      strings.TrimSpace(os.Getenv("INTERNAL_TOKEN")),
		Timeout:    config.EntitlementsTimeout(),
		CacheTTL:   config.EntitlementsCacheTTL(),
		StaleTTL:   config.EntitlementsStaleTTL(),
		MaxEntries: config.EntitlementsMaxEntries(),
	}
}

type cacheItem struct {
	userID    string
	plan      FitnessPlan
	fetchedAt time.Time
}

// Client caches entitlement lookups per user with TTL and stale fallback.
type Client struct {
	cfg  Config
	http *http.Client
	now  func() time.Time

	mu      sync.Mutex
	entries map[string]*list.Element
	order   *list.List
}

// NewClient builds a client, applying defensive defaults to invalid settings.
func NewClient(cfg Config, httpClient *http.Client) *Client {
	cfg.BaseURL = strings.TrimRight(strings.TrimSpace(cfg.BaseURL), "/")
	cfg.Token = strings.TrimSpace(cfg.Token)
	if cfg.Timeout <= 0 {
		cfg.Timeout = defaultTimeout
	}
	if cfg.CacheTTL < 0 {
		cfg.CacheTTL = defaultCacheTTL
	}
	if cfg.StaleTTL < 0 {
		cfg.StaleTTL = defaultStaleTTL
	}
	if cfg.MaxEntries <= 0 {
		cfg.MaxEntries = defaultMaxEntries
	}
	if httpClient == nil {
		httpClient = &http.Client{Timeout: cfg.Timeout}
	}
	return &Client{
		cfg:     cfg,
		http:    httpClient,
		now:     time.Now,
		entries: make(map[string]*list.Element),
		order:   list.New(),
	}
}

var (
	clientOnce    sync.Once
	defaultClient *Client
)

func getClient() *Client {
	clientOnce.Do(func() {
		defaultClient = NewClient(ConfigFromEnv(), nil)
	})
	return defaultClient
}

// Enabled reports whether the integration has enough configuration to call the
// payments service.
func (c *Client) Enabled() bool {
	return c.cfg.BaseURL != "" && c.cfg.Token != ""
}

// Enabled reports whether the default client is configured.
func Enabled() bool {
	return getClient().Enabled()
}

// Fitness returns the FITNESS plan of a user. It never returns an error: any
// lookup failure falls back to the last known plan (up to StaleTTL) or FREE.
func Fitness(userID string) FitnessPlan {
	return getClient().Fitness(userID)
}

// Fitness returns the FITNESS plan of a user using this client.
func (c *Client) Fitness(userID string) FitnessPlan {
	userID = strings.TrimSpace(userID)
	if userID == "" || !c.Enabled() {
		return FreeFitnessPlan()
	}

	now := c.now()
	if plan, ok := c.fresh(userID, now); ok {
		return plan
	}

	plan, err := c.fetch(userID)
	if err != nil {
		return c.fallback(userID, c.now())
	}
	c.store(userID, plan, c.now())
	return plan
}

// CachedUsers reports how many users are currently stored in the cache.
func (c *Client) CachedUsers() int {
	c.mu.Lock()
	defer c.mu.Unlock()
	return len(c.entries)
}

func (c *Client) fresh(userID string, now time.Time) (FitnessPlan, bool) {
	if c.cfg.CacheTTL <= 0 {
		return FitnessPlan{}, false
	}

	c.mu.Lock()
	defer c.mu.Unlock()

	elem, ok := c.entries[userID]
	if !ok {
		return FitnessPlan{}, false
	}
	item := elem.Value.(*cacheItem)
	if now.Sub(item.fetchedAt) >= c.cfg.CacheTTL {
		return FitnessPlan{}, false
	}
	c.order.MoveToFront(elem)
	return item.plan, true
}

func (c *Client) fallback(userID string, now time.Time) FitnessPlan {
	c.mu.Lock()
	defer c.mu.Unlock()

	elem, ok := c.entries[userID]
	if !ok {
		return FreeFitnessPlan()
	}
	item := elem.Value.(*cacheItem)
	if c.cfg.StaleTTL > 0 && now.Sub(item.fetchedAt) <= c.cfg.StaleTTL {
		c.order.MoveToFront(elem)
		return item.plan
	}
	c.removeElement(elem)
	return FreeFitnessPlan()
}

func (c *Client) store(userID string, plan FitnessPlan, now time.Time) {
	c.mu.Lock()
	defer c.mu.Unlock()

	if elem, ok := c.entries[userID]; ok {
		item := elem.Value.(*cacheItem)
		item.plan = plan
		item.fetchedAt = now
		c.order.MoveToFront(elem)
		return
	}

	maxAge := c.cfg.StaleTTL
	if maxAge <= 0 {
		maxAge = c.cfg.CacheTTL
	}
	if maxAge > 0 {
		for elem := c.order.Back(); elem != nil; {
			previous := elem.Prev()
			item := elem.Value.(*cacheItem)
			if now.Sub(item.fetchedAt) > maxAge {
				c.removeElement(elem)
			}
			elem = previous
		}
	}
	for c.order.Len() >= c.cfg.MaxEntries {
		c.removeElement(c.order.Back())
	}

	elem := c.order.PushFront(&cacheItem{userID: userID, plan: plan, fetchedAt: now})
	c.entries[userID] = elem
}

func (c *Client) removeElement(elem *list.Element) {
	if elem == nil {
		return
	}
	item := elem.Value.(*cacheItem)
	delete(c.entries, item.userID)
	c.order.Remove(elem)
}

type responseEnvelope struct {
	UserID string                     `json:"userId"`
	Apps   map[string]json.RawMessage `json:"apps"`
}

type fitnessApp struct {
	Plan     string          `json:"plan"`
	Features map[string]bool `json:"features"`
	Limits   map[string]*int `json:"limits"`
}

func (c *Client) fetch(userID string) (FitnessPlan, error) {
	endpoint := c.cfg.BaseURL + "/internal/entitlements?userId=" + url.QueryEscape(userID)
	request, err := http.NewRequest(http.MethodGet, endpoint, nil)
	if err != nil {
		return FitnessPlan{}, err
	}
	request.Header.Set(internalTokenHeader, c.cfg.Token)
	request.Header.Set("Accept", "application/json")

	response, err := c.http.Do(request)
	if err != nil {
		return FitnessPlan{}, err
	}
	defer response.Body.Close()

	if response.StatusCode != http.StatusOK {
		_, _ = io.Copy(io.Discard, io.LimitReader(response.Body, 4096))
		return FitnessPlan{}, fmt.Errorf("payments service returned %d", response.StatusCode)
	}

	body := responseEnvelope{}
	decoder := json.NewDecoder(io.LimitReader(response.Body, maxResponseBytes))
	if err := decoder.Decode(&body); err != nil {
		return FitnessPlan{}, err
	}

	return planFromEnvelope(body)
}

func planFromEnvelope(body responseEnvelope) (FitnessPlan, error) {
	raw, ok := body.Apps[AppFitness]
	if !ok || len(raw) == 0 || string(raw) == "null" {
		return FreeFitnessPlan(), nil
	}

	app := fitnessApp{}
	if err := json.Unmarshal(raw, &app); err != nil {
		return FitnessPlan{}, err
	}
	return parseFitnessApp(app), nil
}

func parseFitnessApp(app fitnessApp) FitnessPlan {
	if strings.ToUpper(strings.TrimSpace(app.Plan)) != PlanPay {
		return FreeFitnessPlan()
	}

	plan := FitnessPlan{Plan: PlanPay}
	if app.Features[FeatureUnlimitedStudents] {
		plan.UnlimitedStudents = true
		plan.ActiveStudents = nil
	} else {
		plan.ActiveStudents = paidLimit(app.Limits, LimitActiveStudents, FreeActiveStudentsLimit)
	}

	if app.Features[FeatureUnlimitedLibrary] {
		plan.UnlimitedLibrary = true
	} else {
		plan.WorkoutTemplates = paidLimit(app.Limits, LimitWorkoutTemplates, FreeWorkoutTemplatesLimit)
		plan.MealTemplates = paidLimit(app.Limits, LimitMealTemplates, FreeMealTemplatesLimit)
	}

	// A null limit always means unlimited; keep the flags coherent for callers.
	if plan.ActiveStudents == nil {
		plan.UnlimitedStudents = true
	}
	if plan.WorkoutTemplates == nil || plan.MealTemplates == nil {
		// Only treat the library as unlimited when both limits allow it.
		if plan.WorkoutTemplates == nil && plan.MealTemplates == nil {
			plan.UnlimitedLibrary = true
		}
	}

	return plan
}

// paidLimit maps a paid limit. Missing or non-positive values fall back to the
// free default (never granting unlimited by accident); null or a value above
// the free default means unlimited, as agreed for the paid plan.
func paidLimit(limits map[string]*int, key string, freeDefault int) *int {
	value, ok := limits[key]
	if !ok {
		fallback := freeDefault
		return &fallback
	}
	if value == nil {
		return nil
	}
	if *value > freeDefault {
		return nil
	}
	if *value <= 0 {
		fallback := freeDefault
		return &fallback
	}
	limit := *value
	return &limit
}
