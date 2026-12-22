package strava

import (
	"context"
	"crypto/rand"
	"encoding/base64"
	"errors"
	"net/http"
	"net/url"
	"os"
	"strconv"
	"strings"
	"time"

	integration "health/integration/strava"
	stravaschema "health/schemas/strava"
)

const (
	defaultAPIBaseURL   = "https://www.strava.com/api/v3"
	defaultOAuthBaseURL = "https://www.strava.com/oauth"
	defaultReturnPath   = "/app/fitness/"
	defaultSyncDays     = 30
	maxSyncDays         = 365

	stateTTL       = 10 * time.Minute
	refreshSkew    = 5 * time.Minute
	syncPageSize   = 100
	maxSyncPages   = 10
	authorizeScope = "activity:read_all"
)

var (
	ErrNotConfigured     = errors.New("strava integration not configured")
	ErrNotConnected      = errors.New("strava account not connected")
	ErrInvalidState      = errors.New("invalid strava oauth state")
	ErrInvalidCode       = errors.New("invalid strava authorization code")
	ErrOAuthDenied       = errors.New("strava authorization denied")
	ErrReconnectRequired = errors.New("strava connection requires reconnect")
	ErrRateLimited       = errors.New("strava rate limit exceeded")
	ErrUpstream          = errors.New("strava upstream failure")
)

// Config holds the Strava integration environment settings.
type Config struct {
	ClientID           string
	ClientSecret       string
	RedirectURI        string
	ReturnPath         string
	SyncDays           int
	APIBaseURL         string
	OAuthBaseURL       string
	TokenEncryptionKey string
	ServerURL          string
}

// ConfigFromEnv reads the Strava settings from the environment. Base URL
// overrides exist for tests; production uses Strava defaults.
func ConfigFromEnv() Config {
	serverURL := strings.TrimRight(strings.TrimSpace(os.Getenv("SERVER_URL")), "/")
	redirectURI := strings.TrimSpace(os.Getenv("STRAVA_REDIRECT_URI"))
	if redirectURI == "" && serverURL != "" {
		redirectURI = serverURL + "/fitness/strava/callback"
	}

	syncDays := defaultSyncDays
	if parsed, err := strconv.Atoi(strings.TrimSpace(os.Getenv("STRAVA_SYNC_DAYS"))); err == nil && parsed > 0 {
		syncDays = parsed
	}
	if syncDays > maxSyncDays {
		syncDays = maxSyncDays
	}

	returnPath := strings.TrimSpace(os.Getenv("STRAVA_RETURN_PATH"))
	if returnPath == "" {
		returnPath = defaultReturnPath
	}

	apiBaseURL := strings.TrimSpace(os.Getenv("STRAVA_API_BASE_URL"))
	if apiBaseURL == "" {
		apiBaseURL = defaultAPIBaseURL
	}
	oauthBaseURL := strings.TrimSpace(os.Getenv("STRAVA_OAUTH_BASE_URL"))
	if oauthBaseURL == "" {
		oauthBaseURL = defaultOAuthBaseURL
	}

	return Config{
		ClientID:           strings.TrimSpace(os.Getenv("STRAVA_CLIENT_ID")),
		ClientSecret:       strings.TrimSpace(os.Getenv("STRAVA_CLIENT_SECRET")),
		RedirectURI:        redirectURI,
		ReturnPath:         returnPath,
		SyncDays:           syncDays,
		APIBaseURL:         apiBaseURL,
		OAuthBaseURL:       oauthBaseURL,
		TokenEncryptionKey: strings.TrimSpace(os.Getenv("STRAVA_TOKEN_ENCRYPTION_KEY")),
		ServerURL:          serverURL,
	}
}

// Status is the public (token-free) view of a user's Strava connection.
type Status struct {
	Configured   bool
	Connected    bool
	AthleteID    int64
	AthleteName  string
	Scope        string
	ConnectedAt  *time.Time
	LastSyncedAt *time.Time
}

type ConnectResult struct {
	AuthorizeURL string
	ExpiresAt    time.Time
}

type CallbackInput struct {
	Code  string
	State string
	Scope string
	Error string
}

// SyncResult summarizes a manual sync.
type SyncResult struct {
	Imported          int
	Updated           int
	TotalSynced       int
	DatesAffected     []string
	TotalStravaCardio float64
}

// Store is the persistence contract of the Strava integration.
type Store interface {
	SaveState(ctx context.Context, state stravaschema.StravaOauthState) error
	ConsumeState(ctx context.Context, state string, now time.Time) (stravaschema.StravaOauthState, bool, error)
	GetConnection(ctx context.Context, userID string) (stravaschema.StravaConnection, bool, error)
	SaveConnection(ctx context.Context, connection *stravaschema.StravaConnection) error
	DeleteConnection(ctx context.Context, userID string) error
	ApplySync(ctx context.Context, userID string, records []ActivityRecord) (SyncResult, error)
	Disconnect(ctx context.Context, userID string) error
}

type Service struct {
	store    Store
	cfg      Config
	client   integration.Client
	cipher   *integration.TokenCipher
	now      func() time.Time
	newState func() (string, error)
}

func NewService(store Store, cfg Config, client integration.Client) *Service {
	if cfg.APIBaseURL == "" {
		cfg.APIBaseURL = defaultAPIBaseURL
	}
	if cfg.OAuthBaseURL == "" {
		cfg.OAuthBaseURL = defaultOAuthBaseURL
	}
	if cfg.SyncDays <= 0 {
		cfg.SyncDays = defaultSyncDays
	}
	if cfg.ReturnPath == "" {
		cfg.ReturnPath = defaultReturnPath
	}
	if client == nil {
		client = integration.NewHTTPClient(cfg.APIBaseURL, cfg.OAuthBaseURL, cfg.ClientID, cfg.ClientSecret, nil)
	}
	cipher, err := integration.NewTokenCipher(cfg.TokenEncryptionKey)
	if err != nil {
		cipher = nil
	}
	return &Service{
		store:    store,
		cfg:      cfg,
		client:   client,
		cipher:   cipher,
		now:      func() time.Time { return time.Now().UTC() },
		newState: generateState,
	}
}

func (s *Service) Configured() bool {
	return s.cfg.ClientID != "" && s.cfg.ClientSecret != "" && s.cfg.RedirectURI != "" &&
		s.cipher != nil && s.client != nil
}

func generateState() (string, error) {
	buffer := make([]byte, 32)
	if _, err := rand.Read(buffer); err != nil {
		return "", err
	}
	return base64.RawURLEncoding.EncodeToString(buffer), nil
}

func (s *Service) Status(ctx context.Context, userID string) (Status, error) {
	status := Status{Configured: s.Configured()}
	connection, found, err := s.store.GetConnection(ctx, userID)
	if err != nil {
		return Status{}, err
	}
	if !found {
		return status, nil
	}
	status.Connected = true
	status.AthleteID = connection.AthleteID
	status.AthleteName = strings.TrimSpace(connection.AthleteFirstName + " " + connection.AthleteLastName)
	status.Scope = connection.Scope
	connectedAt := connection.ConnectedAt
	status.ConnectedAt = &connectedAt
	status.LastSyncedAt = connection.LastSyncedAt
	return status, nil
}

func (s *Service) Connect(ctx context.Context, userID string) (ConnectResult, error) {
	if !s.Configured() {
		return ConnectResult{}, ErrNotConfigured
	}
	stateValue, err := s.newState()
	if err != nil {
		return ConnectResult{}, err
	}
	now := s.now()
	state := stravaschema.StravaOauthState{
		State:     stateValue,
		UserID:    userID,
		ExpiresAt: now.Add(stateTTL),
		CreatedAt: now,
	}
	if err := s.store.SaveState(ctx, state); err != nil {
		return ConnectResult{}, err
	}
	authorizeURL, err := s.authorizeURL(stateValue)
	if err != nil {
		return ConnectResult{}, err
	}
	return ConnectResult{AuthorizeURL: authorizeURL, ExpiresAt: state.ExpiresAt}, nil
}

func (s *Service) authorizeURL(stateValue string) (string, error) {
	base := strings.TrimRight(s.cfg.OAuthBaseURL, "/") + "/authorize"
	parsed, err := url.Parse(base)
	if err != nil {
		return "", err
	}
	query := parsed.Query()
	query.Set("client_id", s.cfg.ClientID)
	query.Set("redirect_uri", s.cfg.RedirectURI)
	query.Set("response_type", "code")
	query.Set("approval_prompt", "auto")
	query.Set("scope", authorizeScope)
	query.Set("state", stateValue)
	parsed.RawQuery = query.Encode()
	return parsed.String(), nil
}

func (s *Service) Callback(ctx context.Context, input CallbackInput) error {
	if !s.Configured() {
		return ErrNotConfigured
	}
	stateValue := strings.TrimSpace(input.State)
	if stateValue == "" {
		return ErrInvalidState
	}
	state, ok, err := s.store.ConsumeState(ctx, stateValue, s.now())
	if err != nil {
		return err
	}
	if !ok || strings.TrimSpace(state.UserID) == "" {
		return ErrInvalidState
	}
	if strings.TrimSpace(input.Error) != "" {
		return ErrOAuthDenied
	}
	code := strings.TrimSpace(input.Code)
	if code == "" {
		return ErrInvalidCode
	}

	token, err := s.client.ExchangeCode(ctx, code)
	if err != nil {
		return mapCallbackError(err)
	}
	if token.AccessToken == "" || token.RefreshToken == "" {
		return ErrUpstream
	}

	accessEncrypted, err := s.cipher.Encrypt(token.AccessToken)
	if err != nil {
		return err
	}
	refreshEncrypted, err := s.cipher.Encrypt(token.RefreshToken)
	if err != nil {
		return err
	}
	scope := strings.TrimSpace(token.Scope)
	if scope == "" {
		scope = strings.TrimSpace(input.Scope)
	}

	now := s.now()
	connection := &stravaschema.StravaConnection{
		UserID:           state.UserID,
		AthleteID:        token.Athlete.ID,
		AthleteFirstName: token.Athlete.FirstName,
		AthleteLastName:  token.Athlete.LastName,
		AccessToken:      accessEncrypted,
		RefreshToken:     refreshEncrypted,
		TokenExpiresAt:   token.Expiry(now),
		Scope:            scope,
		ConnectedAt:      now,
	}
	return s.store.SaveConnection(ctx, connection)
}

func (s *Service) Sync(ctx context.Context, userID string) (SyncResult, error) {
	if !s.Configured() {
		return SyncResult{}, ErrNotConfigured
	}
	connection, found, err := s.store.GetConnection(ctx, userID)
	if err != nil {
		return SyncResult{}, err
	}
	if !found {
		return SyncResult{}, ErrNotConnected
	}

	accessToken, err := s.cipher.Decrypt(connection.AccessToken)
	if err != nil {
		return SyncResult{}, ErrReconnectRequired
	}
	refreshToken, err := s.cipher.Decrypt(connection.RefreshToken)
	if err != nil {
		return SyncResult{}, ErrReconnectRequired
	}

	now := s.now()
	if !connection.TokenExpiresAt.After(now.Add(refreshSkew)) {
		refreshed, refreshErr := s.client.RefreshToken(ctx, refreshToken)
		if refreshErr != nil {
			if isRefreshRejected(refreshErr) {
				_ = s.store.DeleteConnection(ctx, userID)
				return SyncResult{}, ErrReconnectRequired
			}
			return SyncResult{}, mapSyncError(refreshErr)
		}
		if refreshed.AccessToken == "" {
			return SyncResult{}, ErrUpstream
		}
		accessToken = refreshed.AccessToken
		if refreshed.RefreshToken != "" {
			refreshToken = refreshed.RefreshToken
		}
		accessEncrypted, encryptErr := s.cipher.Encrypt(accessToken)
		if encryptErr != nil {
			return SyncResult{}, encryptErr
		}
		refreshEncrypted, encryptErr := s.cipher.Encrypt(refreshToken)
		if encryptErr != nil {
			return SyncResult{}, encryptErr
		}
		connection.AccessToken = accessEncrypted
		connection.RefreshToken = refreshEncrypted
		connection.TokenExpiresAt = refreshed.Expiry(now)
		if refreshed.Scope != "" {
			connection.Scope = refreshed.Scope
		}
		if err := s.store.SaveConnection(ctx, &connection); err != nil {
			return SyncResult{}, err
		}
	}

	after := now.Add(-time.Duration(s.cfg.SyncDays) * 24 * time.Hour)
	records := make([]ActivityRecord, 0)
	for page := 1; page <= maxSyncPages; page++ {
		activities, fetchErr := s.client.ListActivities(ctx, accessToken, after, page, syncPageSize)
		if fetchErr != nil {
			if isUnauthorized(fetchErr) {
				_ = s.store.DeleteConnection(ctx, userID)
				return SyncResult{}, ErrReconnectRequired
			}
			return SyncResult{}, mapSyncError(fetchErr)
		}
		for _, activity := range activities {
			if record, ok := MapActivity(activity); ok {
				records = append(records, record)
			}
		}
		if len(activities) < syncPageSize {
			break
		}
	}

	result, err := s.store.ApplySync(ctx, userID, DedupeActivityRecords(records))
	if err != nil {
		return SyncResult{}, err
	}

	syncedAt := now
	connection.LastSyncedAt = &syncedAt
	if err := s.store.SaveConnection(ctx, &connection); err != nil {
		return SyncResult{}, err
	}
	return result, nil
}

func (s *Service) Disconnect(ctx context.Context, userID string) error {
	return s.store.Disconnect(ctx, userID)
}

// ReturnURL builds the frontend redirect target with the strava outcome query.
func (s *Service) ReturnURL(status string) string {
	base := strings.TrimRight(strings.TrimSpace(s.cfg.ServerURL), "/")
	path := strings.TrimSpace(s.cfg.ReturnPath)
	if path == "" {
		path = defaultReturnPath
	}
	if !strings.HasPrefix(path, "/") {
		path = "/" + path
	}
	parsed, err := url.Parse(base + path)
	if err != nil {
		return base + path
	}
	query := parsed.Query()
	query.Set("strava", status)
	parsed.RawQuery = query.Encode()
	return parsed.String()
}

func mapCallbackError(err error) error {
	var apiErr *integration.APIError
	if errors.As(err, &apiErr) {
		switch apiErr.StatusCode {
		case http.StatusTooManyRequests:
			return ErrRateLimited
		case http.StatusUnauthorized, http.StatusBadRequest:
			return ErrInvalidCode
		default:
			return ErrUpstream
		}
	}
	return ErrUpstream
}

func mapSyncError(err error) error {
	var apiErr *integration.APIError
	if errors.As(err, &apiErr) {
		switch apiErr.StatusCode {
		case http.StatusTooManyRequests:
			return ErrRateLimited
		default:
			return ErrUpstream
		}
	}
	return ErrUpstream
}

func isRefreshRejected(err error) bool {
	var apiErr *integration.APIError
	if errors.As(err, &apiErr) {
		return apiErr.StatusCode == http.StatusUnauthorized || apiErr.StatusCode == http.StatusBadRequest
	}
	return false
}

func isUnauthorized(err error) bool {
	var apiErr *integration.APIError
	if errors.As(err, &apiErr) {
		return apiErr.StatusCode == http.StatusUnauthorized || apiErr.StatusCode == http.StatusForbidden
	}
	return false
}
