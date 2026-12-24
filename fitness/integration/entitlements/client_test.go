package entitlements

import (
	"fmt"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync/atomic"
	"testing"
	"time"
)

type testClock struct {
	now time.Time
}

func (c *testClock) Now() time.Time {
	return c.now
}

func (c *testClock) Advance(d time.Duration) {
	c.now = c.now.Add(d)
}

func newTestClient(baseURL, token string, clock *testClock, mutate func(*Config)) *Client {
	cfg := Config{
		BaseURL:    baseURL,
		Token:      token,
		Timeout:    time.Second,
		CacheTTL:   60 * time.Second,
		StaleTTL:   24 * time.Hour,
		MaxEntries: 100,
	}
	if mutate != nil {
		mutate(&cfg)
	}
	client := NewClient(cfg, nil)
	if clock != nil {
		client.now = clock.Now
	}
	return client
}

func entitlementJSON(userID, fitness string) string {
	return fmt.Sprintf(`{"userId":%q,"apps":{"FINANCES":{"plan":"FREE"},"FITNESS":%s}}`, userID, fitness)
}

func paidUnlimitedFitness() string {
	return `{"plan":"PAY","features":{"unlimitedStudents":true,"unlimitedLibrary":true},"limits":{"activeStudents":null,"workoutTemplates":null,"mealTemplates":null}}`
}

func assertFree(t *testing.T, plan FitnessPlan) {
	t.Helper()
	if plan.Plan != PlanFree || plan.UnlimitedStudents || plan.UnlimitedLibrary {
		t.Fatalf("expected FREE plan, got %+v", plan)
	}
	if plan.ActiveStudents == nil || *plan.ActiveStudents != FreeActiveStudentsLimit {
		t.Fatalf("expected activeStudents=%d, got %+v", FreeActiveStudentsLimit, plan.ActiveStudents)
	}
	if plan.WorkoutTemplates == nil || *plan.WorkoutTemplates != FreeWorkoutTemplatesLimit {
		t.Fatalf("expected workoutTemplates=%d, got %+v", FreeWorkoutTemplatesLimit, plan.WorkoutTemplates)
	}
	if plan.MealTemplates == nil || *plan.MealTemplates != FreeMealTemplatesLimit {
		t.Fatalf("expected mealTemplates=%d, got %+v", FreeMealTemplatesLimit, plan.MealTemplates)
	}
}

func TestClientDisabledWithoutConfig(t *testing.T) {
	var calls int32
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		atomic.AddInt32(&calls, 1)
		w.WriteHeader(http.StatusOK)
	}))
	defer server.Close()

	for _, cfg := range []Config{
		{BaseURL: "", Token: "token"},
		{BaseURL: server.URL, Token: ""},
		{BaseURL: "", Token: ""},
	} {
		client := NewClient(cfg, nil)
		if client.Enabled() {
			t.Fatalf("expected disabled client for %+v", cfg)
		}
		assertFree(t, client.Fitness("user-1"))
	}
	if calls != 0 {
		t.Fatalf("disabled client must not call the server, got %d calls", calls)
	}
}

func TestClientEnabledRequiresBaseURLAndToken(t *testing.T) {
	client := NewClient(Config{BaseURL: "http://payments:8282/", Token: " secret "}, nil)
	if !client.Enabled() {
		t.Fatal("expected enabled client")
	}
	if client.cfg.BaseURL != "http://payments:8282" || client.cfg.Token != "secret" {
		t.Fatalf("config was not normalized: %+v", client.cfg)
	}
}

func TestClientFetchesPaidPlanAndSendsContract(t *testing.T) {
	var seenPath, seenQuery, seenToken, seenAccept string
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		seenPath = r.URL.Path
		seenQuery = r.URL.Query().Get("userId")
		seenToken = r.Header.Get(internalTokenHeader)
		seenAccept = r.Header.Get("Accept")
		w.Header().Set("Content-Type", "application/json")
		_, _ = w.Write([]byte(entitlementJSON(seenQuery, paidUnlimitedFitness())))
	}))
	defer server.Close()

	clock := &testClock{now: time.Date(2026, 12, 20, 12, 0, 0, 0, time.UTC)}
	client := newTestClient(server.URL, "internal-secret", clock, nil)

	plan := client.Fitness("user-1")
	if plan.Plan != PlanPay || !plan.UnlimitedStudents || !plan.UnlimitedLibrary {
		t.Fatalf("expected unlimited PAY plan, got %+v", plan)
	}
	if plan.ActiveStudents != nil || plan.WorkoutTemplates != nil || plan.MealTemplates != nil {
		t.Fatalf("expected nil limits for unlimited PAY plan, got %+v", plan)
	}
	if seenPath != "/internal/entitlements" || seenQuery != "user-1" {
		t.Fatalf("unexpected request path/query: path=%q query=%q", seenPath, seenQuery)
	}
	if seenToken != "internal-secret" || seenAccept != "application/json" {
		t.Fatalf("unexpected headers: token=%q accept=%q", seenToken, seenAccept)
	}
}

func TestClientParsesPaidVariants(t *testing.T) {
	cases := []struct {
		name       string
		fitness    string
		assertPlan func(t *testing.T, plan FitnessPlan)
	}{
		{
			name:    "numeric limits above free are unlimited",
			fitness: `{"plan":"PAY","features":{"unlimitedStudents":false,"unlimitedLibrary":false},"limits":{"activeStudents":11,"workoutTemplates":6,"mealTemplates":6}}`,
			assertPlan: func(t *testing.T, plan FitnessPlan) {
				if !plan.UnlimitedStudents || !plan.UnlimitedLibrary || plan.ActiveStudents != nil || plan.WorkoutTemplates != nil || plan.MealTemplates != nil {
					t.Fatalf("expected unlimited plan for limits above free, got %+v", plan)
				}
			},
		},
		{
			name:    "null limits are unlimited",
			fitness: `{"plan":"PAY","limits":{"activeStudents":null,"workoutTemplates":null,"mealTemplates":null}}`,
			assertPlan: func(t *testing.T, plan FitnessPlan) {
				if !plan.UnlimitedStudents || !plan.UnlimitedLibrary || plan.ActiveStudents != nil || plan.WorkoutTemplates != nil || plan.MealTemplates != nil {
					t.Fatalf("expected unlimited plan for null limits, got %+v", plan)
				}
			},
		},
		{
			name:    "features alone grant unlimited",
			fitness: `{"plan":"PAY","features":{"unlimitedStudents":true,"unlimitedLibrary":true}}`,
			assertPlan: func(t *testing.T, plan FitnessPlan) {
				if !plan.UnlimitedStudents || !plan.UnlimitedLibrary {
					t.Fatalf("expected unlimited features, got %+v", plan)
				}
			},
		},
		{
			name:    "lower numeric limits are respected",
			fitness: `{"plan":"PAY","limits":{"activeStudents":3,"workoutTemplates":2,"mealTemplates":4}}`,
			assertPlan: func(t *testing.T, plan FitnessPlan) {
				if plan.ActiveStudents == nil || *plan.ActiveStudents != 3 || plan.WorkoutTemplates == nil || *plan.WorkoutTemplates != 2 || plan.MealTemplates == nil || *plan.MealTemplates != 4 {
					t.Fatalf("expected bounded limits, got %+v", plan)
				}
			},
		},
		{
			name:    "missing limits on PAY keep free defaults",
			fitness: `{"plan":"PAY","features":{}}`,
			assertPlan: func(t *testing.T, plan FitnessPlan) {
				if plan.UnlimitedStudents || plan.UnlimitedLibrary || plan.ActiveStudents == nil || *plan.ActiveStudents != FreeActiveStudentsLimit {
					t.Fatalf("expected safe FREE defaults, got %+v", plan)
				}
			},
		},
		{
			name:    "non-positive limits keep free defaults",
			fitness: `{"plan":"PAY","limits":{"activeStudents":0,"workoutTemplates":-5,"mealTemplates":0}}`,
			assertPlan: func(t *testing.T, plan FitnessPlan) {
				if plan.ActiveStudents == nil || *plan.ActiveStudents != FreeActiveStudentsLimit {
					t.Fatalf("expected safe defaults for non-positive limits, got %+v", plan)
				}
				if plan.WorkoutTemplates == nil || *plan.WorkoutTemplates != FreeWorkoutTemplatesLimit {
					t.Fatalf("expected safe defaults for non-positive limits, got %+v", plan)
				}
			},
		},
	}

	for _, testCase := range cases {
		t.Run(testCase.name, func(t *testing.T) {
			server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
				_, _ = w.Write([]byte(entitlementJSON("user-1", testCase.fitness)))
			}))
			defer server.Close()

			client := newTestClient(server.URL, "token", nil, nil)
			testCase.assertPlan(t, client.Fitness("user-1"))
		})
	}
}

func TestClientUnknownOrInvalidPayloadFallsBackToFree(t *testing.T) {
	payloads := []string{
		`{"userId":"user-1","apps":{"FITNESS":{"plan":"GOLD","features":{"unlimitedStudents":true,"unlimitedLibrary":true}}}}`,
		`{"userId":"user-1","apps":{"FINANCES":{"plan":"PAY"}}}`,
		`{"userId":"user-1","apps":{"FITNESS":null}}`,
		`{"userId":"user-1"}`,
		`{"userId":"user-1","apps":{"FITNESS":{"plan":123}}}`,
		`{"userId":"user-1","apps":{"FITNESS":{"plan":"PAY","features":{"unlimitedStudents":"yes"}}}}`,
		`not-json`,
		`{`,
	}

	for _, payload := range payloads {
		server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			_, _ = w.Write([]byte(payload))
		}))
		client := newTestClient(server.URL, "token", nil, nil)
		assertFree(t, client.Fitness("user-1"))
		server.Close()
	}
}

func TestClientHTTPFailuresFallBackToFree(t *testing.T) {
	statuses := []int{http.StatusForbidden, http.StatusBadRequest, http.StatusInternalServerError, http.StatusServiceUnavailable}
	for _, status := range statuses {
		server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			w.WriteHeader(status)
		}))
		client := newTestClient(server.URL, "token", nil, nil)
		assertFree(t, client.Fitness("user-1"))
		server.Close()
	}

	// Timeout: server sleeps longer than the configured client timeout.
	slow := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		time.Sleep(200 * time.Millisecond)
		_, _ = w.Write([]byte(entitlementJSON("user-1", paidUnlimitedFitness())))
	}))
	defer slow.Close()
	client := newTestClient(slow.URL, "token", nil, func(cfg *Config) {
		cfg.Timeout = 20 * time.Millisecond
	})
	started := time.Now()
	assertFree(t, client.Fitness("user-1"))
	if time.Since(started) > time.Second {
		t.Fatalf("lookup was not bounded by the timeout: %s", time.Since(started))
	}

	// Connection refused.
	dead := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {}))
	deadURL := dead.URL
	dead.Close()
	client = newTestClient(deadURL, "token", nil, nil)
	assertFree(t, client.Fitness("user-1"))
}

func TestClientCachesWithinTTLAndRefetchesAfter(t *testing.T) {
	var calls int32
	body := entitlementJSON("user-1", paidUnlimitedFitness())
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		atomic.AddInt32(&calls, 1)
		_, _ = w.Write([]byte(body))
	}))
	defer server.Close()

	clock := &testClock{now: time.Date(2026, 12, 20, 12, 0, 0, 0, time.UTC)}
	client := newTestClient(server.URL, "token", clock, nil)

	if plan := client.Fitness("user-1"); plan.Plan != PlanPay {
		t.Fatalf("expected PAY, got %+v", plan)
	}
	clock.Advance(59 * time.Second)
	if plan := client.Fitness("user-1"); plan.Plan != PlanPay {
		t.Fatalf("expected cached PAY, got %+v", plan)
	}
	if calls != 1 {
		t.Fatalf("expected 1 call within TTL, got %d", calls)
	}

	clock.Advance(2 * time.Second) // total 61s > 60s TTL
	if plan := client.Fitness("user-1"); plan.Plan != PlanPay {
		t.Fatalf("expected refreshed PAY, got %+v", plan)
	}
	if calls != 2 {
		t.Fatalf("expected refetch after TTL, got %d calls", calls)
	}
}

func TestClientStaleFallbackUpTo24Hours(t *testing.T) {
	var calls int32
	fail := int32(0)
	body := entitlementJSON("user-1", paidUnlimitedFitness())
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		atomic.AddInt32(&calls, 1)
		if atomic.LoadInt32(&fail) == 1 {
			w.WriteHeader(http.StatusInternalServerError)
			return
		}
		_, _ = w.Write([]byte(body))
	}))
	defer server.Close()

	clock := &testClock{now: time.Date(2026, 12, 20, 12, 0, 0, 0, time.UTC)}
	client := newTestClient(server.URL, "token", clock, nil)

	if plan := client.Fitness("user-1"); plan.Plan != PlanPay {
		t.Fatalf("expected initial PAY, got %+v", plan)
	}
	atomic.StoreInt32(&fail, 1)

	clock.Advance(5 * time.Minute) // past fresh TTL, within stale window
	if plan := client.Fitness("user-1"); plan.Plan != PlanPay || !plan.UnlimitedStudents {
		t.Fatalf("expected stale PAY fallback, got %+v", plan)
	}
	clock.Advance(23 * time.Hour) // still within 24h from fetch
	if plan := client.Fitness("user-1"); plan.Plan != PlanPay {
		t.Fatalf("expected stale PAY within 24h, got %+v", plan)
	}
	if calls != 3 {
		t.Fatalf("expected fetch attempts on each expired call, got %d", calls)
	}

	clock.Advance(2 * time.Hour) // total > 24h with payments still down
	assertFree(t, client.Fitness("user-1"))
	if client.CachedUsers() != 0 {
		t.Fatalf("expired stale entry should be evicted, got %d entries", client.CachedUsers())
	}

	// Recovery after expiry stores the fresh value again.
	atomic.StoreInt32(&fail, 0)
	if plan := client.Fitness("user-1"); plan.Plan != PlanPay {
		t.Fatalf("expected recovery to PAY, got %+v", plan)
	}
}

func TestClientStaleDisabledFallsBackToFree(t *testing.T) {
	var fail int32
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if atomic.LoadInt32(&fail) == 1 {
			w.WriteHeader(http.StatusInternalServerError)
			return
		}
		_, _ = w.Write([]byte(entitlementJSON("user-1", paidUnlimitedFitness())))
	}))
	defer server.Close()

	clock := &testClock{now: time.Date(2026, 12, 20, 12, 0, 0, 0, time.UTC)}
	client := newTestClient(server.URL, "token", clock, func(cfg *Config) {
		cfg.CacheTTL = 0
		cfg.StaleTTL = 0
	})
	if plan := client.Fitness("user-1"); plan.Plan != PlanPay {
		t.Fatalf("expected PAY, got %+v", plan)
	}
	atomic.StoreInt32(&fail, 1)
	assertFree(t, client.Fitness("user-1"))
}

func TestClientCacheTTLZeroRefetchesEveryTime(t *testing.T) {
	var calls int32
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		atomic.AddInt32(&calls, 1)
		_, _ = w.Write([]byte(entitlementJSON("user-1", paidUnlimitedFitness())))
	}))
	defer server.Close()

	client := newTestClient(server.URL, "token", nil, func(cfg *Config) {
		cfg.CacheTTL = 0
	})
	_ = client.Fitness("user-1")
	_ = client.Fitness("user-1")
	if calls != 2 {
		t.Fatalf("expected 2 calls with cache disabled, got %d", calls)
	}
}

func TestClientCacheMaxEntriesEvictsLeastRecentlyUsed(t *testing.T) {
	var calls int32
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		atomic.AddInt32(&calls, 1)
		_, _ = w.Write([]byte(entitlementJSON(r.URL.Query().Get("userId"), paidUnlimitedFitness())))
	}))
	defer server.Close()

	clock := &testClock{now: time.Date(2026, 12, 20, 12, 0, 0, 0, time.UTC)}
	client := newTestClient(server.URL, "token", clock, func(cfg *Config) {
		cfg.MaxEntries = 2
	})

	_ = client.Fitness("a")
	_ = client.Fitness("b")
	_ = client.Fitness("a") // a is now more recent than b
	_ = client.Fitness("c") // evicts b
	if client.CachedUsers() != 2 {
		t.Fatalf("expected cache capped at 2, got %d", client.CachedUsers())
	}
	before := atomic.LoadInt32(&calls)
	_ = client.Fitness("a") // still cached
	if atomic.LoadInt32(&calls) != before {
		t.Fatal("a should still be cached after LRU touch")
	}
	_ = client.Fitness("b") // was evicted, refetches
	if atomic.LoadInt32(&calls) != before+1 {
		t.Fatal("b should have been evicted and refetched")
	}
}

func TestClientPrunesExpiredEntriesOnStore(t *testing.T) {
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		_, _ = w.Write([]byte(entitlementJSON(r.URL.Query().Get("userId"), paidUnlimitedFitness())))
	}))
	defer server.Close()

	clock := &testClock{now: time.Date(2026, 12, 20, 12, 0, 0, 0, time.UTC)}
	client := newTestClient(server.URL, "token", clock, nil)
	_ = client.Fitness("old")
	clock.Advance(25 * time.Hour)
	_ = client.Fitness("new")
	if client.CachedUsers() != 1 {
		t.Fatalf("expected expired entries pruned, got %d cached users", client.CachedUsers())
	}
	if _, exists := client.entries["old"]; exists {
		t.Fatal("old entry should have been pruned")
	}
	if _, exists := client.entries["new"]; !exists {
		t.Fatal("new entry should be cached")
	}
}

func TestClientDoesNotLogTokenOrPayload(t *testing.T) {
	// The client intentionally has no logger; this guard documents that the
	// error values never concatenate the token or response body.
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.WriteHeader(http.StatusForbidden)
		_, _ = w.Write([]byte(`{"secret":"should-not-leak"}`))
	}))
	defer server.Close()

	client := newTestClient(server.URL, "super-secret-token", nil, nil)
	_, err := client.fetch("user-1")
	if err == nil {
		t.Fatal("expected error from 403 response")
	}
	if strings.Contains(err.Error(), "super-secret-token") || strings.Contains(err.Error(), "should-not-leak") {
		t.Fatalf("error must not expose token or payload: %v", err)
	}
}
