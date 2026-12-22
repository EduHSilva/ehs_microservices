package strava

import (
	"context"
	"encoding/base64"
	"encoding/json"
	"errors"
	"fmt"
	"net/http"
	"net/http/httptest"
	"net/url"
	"strings"
	"testing"
	"time"

	integration "health/integration/strava"
	stravaschema "health/schemas/strava"
)

var (
	testFixedNow = time.Date(2026, 12, 20, 12, 0, 0, 0, time.UTC)
	testKey      = base64.StdEncoding.EncodeToString([]byte("0123456789abcdef0123456789abcdef"))
)

type fakeStore struct {
	states             map[string]stravaschema.StravaOauthState
	connection         *stravaschema.StravaConnection
	saveStateErr       error
	saveConnectionErr  error
	applyErr           error
	applyResult        SyncResult
	applied            []ActivityRecord
	applyCalls         int
	savedConnections   int
	disconnected       []string
	deletedConnections []string
}

func newFakeStore() *fakeStore {
	return &fakeStore{states: map[string]stravaschema.StravaOauthState{}}
}

func (s *fakeStore) SaveState(ctx context.Context, state stravaschema.StravaOauthState) error {
	if s.saveStateErr != nil {
		return s.saveStateErr
	}
	if s.states == nil {
		s.states = map[string]stravaschema.StravaOauthState{}
	}
	s.states[state.State] = state
	return nil
}

func (s *fakeStore) ConsumeState(ctx context.Context, value string, now time.Time) (stravaschema.StravaOauthState, bool, error) {
	state, ok := s.states[value]
	if !ok {
		return stravaschema.StravaOauthState{}, false, nil
	}
	delete(s.states, value)
	if now.After(state.ExpiresAt) {
		return stravaschema.StravaOauthState{}, false, nil
	}
	return state, true, nil
}

func (s *fakeStore) GetConnection(ctx context.Context, userID string) (stravaschema.StravaConnection, bool, error) {
	if s.connection == nil || s.connection.UserID != userID {
		return stravaschema.StravaConnection{}, false, nil
	}
	return *s.connection, true, nil
}

func (s *fakeStore) SaveConnection(ctx context.Context, connection *stravaschema.StravaConnection) error {
	if s.saveConnectionErr != nil {
		return s.saveConnectionErr
	}
	copied := *connection
	s.connection = &copied
	s.savedConnections++
	return nil
}

func (s *fakeStore) DeleteConnection(ctx context.Context, userID string) error {
	s.deletedConnections = append(s.deletedConnections, userID)
	s.connection = nil
	return nil
}

func (s *fakeStore) ApplySync(ctx context.Context, userID string, records []ActivityRecord) (SyncResult, error) {
	s.applyCalls++
	if s.applyErr != nil {
		return SyncResult{}, s.applyErr
	}
	s.applied = append([]ActivityRecord(nil), records...)
	result := s.applyResult
	if result.DatesAffected == nil {
		result.DatesAffected = []string{}
	}
	return result, nil
}

func (s *fakeStore) Disconnect(ctx context.Context, userID string) error {
	s.disconnected = append(s.disconnected, userID)
	s.connection = nil
	return nil
}

func testConfig(serverURL string) Config {
	return Config{
		ClientID:           "client-id",
		ClientSecret:       "client-secret",
		RedirectURI:        "https://app.example.com/fitness/strava/callback",
		ReturnPath:         "/app/fitness/",
		SyncDays:           30,
		APIBaseURL:         serverURL + "/api/v3",
		OAuthBaseURL:       serverURL + "/oauth",
		TokenEncryptionKey: testKey,
		ServerURL:          "https://app.example.com",
	}
}

func mustCipher(t *testing.T) *integration.TokenCipher {
	t.Helper()
	cipher, err := integration.NewTokenCipher(testKey)
	if err != nil {
		t.Fatalf("NewTokenCipher: %v", err)
	}
	return cipher
}

func encryptedConnection(t *testing.T, accessToken, refreshToken string, expiresAt time.Time) *stravaschema.StravaConnection {
	t.Helper()
	cipher := mustCipher(t)
	access, err := cipher.Encrypt(accessToken)
	if err != nil {
		t.Fatalf("encrypt access: %v", err)
	}
	refresh, err := cipher.Encrypt(refreshToken)
	if err != nil {
		t.Fatalf("encrypt refresh: %v", err)
	}
	return &stravaschema.StravaConnection{
		UserID:           "user-1",
		AthleteID:        99,
		AthleteFirstName: "Ana",
		AthleteLastName:  "Silva",
		AccessToken:      access,
		RefreshToken:     refresh,
		TokenExpiresAt:   expiresAt,
		Scope:            "activity:read_all",
		ConnectedAt:      testFixedNow.Add(-time.Hour),
	}
}

func TestStatusNotConfiguredAndDisconnected(t *testing.T) {
	store := newFakeStore()
	service := NewService(store, Config{}, nil)

	status, err := service.Status(context.Background(), "user-1")
	if err != nil {
		t.Fatalf("Status: %v", err)
	}
	if status.Configured || status.Connected {
		t.Fatalf("expected unconfigured and disconnected: %+v", status)
	}
}

func TestStatusConnected(t *testing.T) {
	store := newFakeStore()
	lastSynced := testFixedNow.Add(-10 * time.Minute)
	connection := encryptedConnection(t, "a", "r", testFixedNow.Add(time.Hour))
	connection.LastSyncedAt = &lastSynced
	store.connection = connection
	service := NewService(store, testConfig("https://strava.test"), nil)

	status, err := service.Status(context.Background(), "user-1")
	if err != nil {
		t.Fatalf("Status: %v", err)
	}
	if !status.Configured || !status.Connected {
		t.Fatalf("expected configured and connected: %+v", status)
	}
	if status.AthleteID != 99 || status.AthleteName != "Ana Silva" || status.Scope != "activity:read_all" {
		t.Fatalf("unexpected athlete info: %+v", status)
	}
	if status.ConnectedAt == nil || !status.ConnectedAt.Equal(connection.ConnectedAt) {
		t.Fatalf("unexpected connectedAt: %v", status.ConnectedAt)
	}
	if status.LastSyncedAt == nil || !status.LastSyncedAt.Equal(lastSynced) {
		t.Fatalf("unexpected lastSyncedAt: %v", status.LastSyncedAt)
	}
}

func TestConnectNotConfigured(t *testing.T) {
	service := NewService(newFakeStore(), Config{}, nil)
	if _, err := service.Connect(context.Background(), "user-1"); !errors.Is(err, ErrNotConfigured) {
		t.Fatalf("expected ErrNotConfigured, got %v", err)
	}
}

func TestConnectBuildsAuthorizeURLAndStoresState(t *testing.T) {
	store := newFakeStore()
	service := NewService(store, testConfig("https://strava.test"), nil)
	service.now = func() time.Time { return testFixedNow }

	result, err := service.Connect(context.Background(), "user-1")
	if err != nil {
		t.Fatalf("Connect: %v", err)
	}
	if !result.ExpiresAt.Equal(testFixedNow.Add(stateTTL)) {
		t.Fatalf("unexpected state expiry: %v", result.ExpiresAt)
	}

	parsed, err := url.Parse(result.AuthorizeURL)
	if err != nil {
		t.Fatalf("parse authorize url: %v", err)
	}
	if parsed.Scheme != "https" || parsed.Host != "strava.test" || parsed.Path != "/oauth/authorize" {
		t.Fatalf("unexpected authorize url: %s", result.AuthorizeURL)
	}
	query := parsed.Query()
	if query.Get("client_id") != "client-id" || query.Get("response_type") != "code" ||
		query.Get("scope") != "activity:read_all" || query.Get("approval_prompt") != "auto" ||
		query.Get("redirect_uri") != "https://app.example.com/fitness/strava/callback" {
		t.Fatalf("unexpected authorize query: %v", query)
	}
	stateValue := query.Get("state")
	if len(stateValue) < 32 {
		t.Fatalf("state should be random and long enough, got %q", stateValue)
	}
	stored, ok := store.states[stateValue]
	if !ok {
		t.Fatal("state was not saved")
	}
	if stored.UserID != "user-1" || !stored.ExpiresAt.Equal(testFixedNow.Add(stateTTL)) {
		t.Fatalf("unexpected stored state: %+v", stored)
	}

	second, err := service.Connect(context.Background(), "user-1")
	if err != nil {
		t.Fatalf("second Connect: %v", err)
	}
	if second.AuthorizeURL == result.AuthorizeURL {
		t.Fatal("state should be unique per connect")
	}
}

func TestConnectStateStoreError(t *testing.T) {
	store := newFakeStore()
	store.saveStateErr = errors.New("db down")
	service := NewService(store, testConfig("https://strava.test"), nil)
	if _, err := service.Connect(context.Background(), "user-1"); err == nil {
		t.Fatal("expected error")
	}
}

func TestCallbackExchangesCodeAndStoresEncryptedTokens(t *testing.T) {
	var gotForm url.Values
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path != "/oauth/token" {
			http.NotFound(w, r)
			return
		}
		_ = r.ParseForm()
		gotForm = r.PostForm
		_ = json.NewEncoder(w).Encode(map[string]any{
			"access_token":  "access-plain",
			"refresh_token": "refresh-plain",
			"expires_at":    testFixedNow.Add(6 * time.Hour).Unix(),
			"scope":         "activity:read_all",
			"athlete":       map[string]any{"id": 555, "firstname": "Ana", "lastname": "Silva"},
		})
	}))
	defer server.Close()

	store := newFakeStore()
	store.states["state-1"] = stravaschema.StravaOauthState{
		State:     "state-1",
		UserID:    "user-1",
		ExpiresAt: testFixedNow.Add(5 * time.Minute),
		CreatedAt: testFixedNow,
	}
	service := NewService(store, testConfig(server.URL), nil)
	service.now = func() time.Time { return testFixedNow }

	err := service.Callback(context.Background(), CallbackInput{
		Code:  "auth-code",
		State: "state-1",
		Scope: "read",
	})
	if err != nil {
		t.Fatalf("Callback: %v", err)
	}
	if gotForm.Get("grant_type") != "authorization_code" || gotForm.Get("code") != "auth-code" ||
		gotForm.Get("client_id") != "client-id" || gotForm.Get("client_secret") != "client-secret" {
		t.Fatalf("unexpected token form: %v", gotForm)
	}
	if _, stillThere := store.states["state-1"]; stillThere {
		t.Fatal("state must be single-use and deleted after consumption")
	}
	if store.connection == nil {
		t.Fatal("connection was not saved")
	}
	connection := store.connection
	if connection.UserID != "user-1" || connection.AthleteID != 555 ||
		connection.AthleteFirstName != "Ana" || connection.AthleteLastName != "Silva" ||
		connection.Scope != "activity:read_all" || !connection.ConnectedAt.Equal(testFixedNow) {
		t.Fatalf("unexpected connection: %+v", connection)
	}
	if !connection.TokenExpiresAt.Equal(testFixedNow.Add(6 * time.Hour)) {
		t.Fatalf("unexpected token expiry: %v", connection.TokenExpiresAt)
	}
	if connection.AccessToken == "access-plain" || connection.RefreshToken == "refresh-plain" {
		t.Fatal("tokens must be stored encrypted")
	}
	if strings.Contains(connection.AccessToken, "access-plain") || strings.Contains(connection.RefreshToken, "refresh-plain") {
		t.Fatal("encrypted token must not contain plaintext")
	}
	cipher := mustCipher(t)
	access, err := cipher.Decrypt(connection.AccessToken)
	if err != nil || access != "access-plain" {
		t.Fatalf("decrypt access: %q, %v", access, err)
	}
	refresh, err := cipher.Decrypt(connection.RefreshToken)
	if err != nil || refresh != "refresh-plain" {
		t.Fatalf("decrypt refresh: %q, %v", refresh, err)
	}
}

func TestCallbackFailures(t *testing.T) {
	store := newFakeStore()
	service := NewService(store, testConfig("https://strava.test"), nil)
	service.now = func() time.Time { return testFixedNow }

	if err := service.Callback(context.Background(), CallbackInput{}); !errors.Is(err, ErrInvalidState) {
		t.Fatalf("empty state: expected ErrInvalidState, got %v", err)
	}
	if err := service.Callback(context.Background(), CallbackInput{State: "missing", Code: "c"}); !errors.Is(err, ErrInvalidState) {
		t.Fatalf("unknown state: expected ErrInvalidState, got %v", err)
	}

	store.states["expired"] = stravaschema.StravaOauthState{
		State: "expired", UserID: "user-1", ExpiresAt: testFixedNow.Add(-time.Minute),
	}
	if err := service.Callback(context.Background(), CallbackInput{State: "expired", Code: "c"}); !errors.Is(err, ErrInvalidState) {
		t.Fatalf("expired state: expected ErrInvalidState, got %v", err)
	}
	if _, stillThere := store.states["expired"]; stillThere {
		t.Fatal("expired state should be deleted on consumption")
	}

	store.states["denied"] = stravaschema.StravaOauthState{
		State: "denied", UserID: "user-1", ExpiresAt: testFixedNow.Add(5 * time.Minute),
	}
	if err := service.Callback(context.Background(), CallbackInput{State: "denied", Error: "access_denied"}); !errors.Is(err, ErrOAuthDenied) {
		t.Fatalf("error param: expected ErrOAuthDenied, got %v", err)
	}
	if store.connection != nil {
		t.Fatal("connection must not be saved when authorization is denied")
	}

	store.states["nocode"] = stravaschema.StravaOauthState{
		State: "nocode", UserID: "user-1", ExpiresAt: testFixedNow.Add(5 * time.Minute),
	}
	if err := service.Callback(context.Background(), CallbackInput{State: "nocode"}); !errors.Is(err, ErrInvalidCode) {
		t.Fatalf("missing code: expected ErrInvalidCode, got %v", err)
	}
}

func TestCallbackMapsTokenEndpointErrors(t *testing.T) {
	status := http.StatusBadRequest
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.WriteHeader(status)
	}))
	defer server.Close()

	store := newFakeStore()
	store.states["state-1"] = stravaschema.StravaOauthState{
		State: "state-1", UserID: "user-1", ExpiresAt: testFixedNow.Add(5 * time.Minute),
	}
	service := NewService(store, testConfig(server.URL), nil)
	service.now = func() time.Time { return testFixedNow }

	err := service.Callback(context.Background(), CallbackInput{Code: "bad", State: "state-1"})
	if !errors.Is(err, ErrInvalidCode) {
		t.Fatalf("400 should map to ErrInvalidCode, got %v", err)
	}
	if store.connection != nil {
		t.Fatal("connection must not be saved on exchange failure")
	}

	status = http.StatusInternalServerError
	store.states["state-2"] = stravaschema.StravaOauthState{
		State: "state-2", UserID: "user-1", ExpiresAt: testFixedNow.Add(5 * time.Minute),
	}
	err = service.Callback(context.Background(), CallbackInput{Code: "bad", State: "state-2"})
	if !errors.Is(err, ErrUpstream) {
		t.Fatalf("500 should map to ErrUpstream, got %v", err)
	}
}

func TestCallbackNotConfigured(t *testing.T) {
	service := NewService(newFakeStore(), Config{}, nil)
	if err := service.Callback(context.Background(), CallbackInput{Code: "c", State: "s"}); !errors.Is(err, ErrNotConfigured) {
		t.Fatalf("expected ErrNotConfigured, got %v", err)
	}
}

func TestSyncNotConnectedAndNotConfigured(t *testing.T) {
	service := NewService(newFakeStore(), Config{}, nil)
	if _, err := service.Sync(context.Background(), "user-1"); !errors.Is(err, ErrNotConfigured) {
		t.Fatalf("expected ErrNotConfigured, got %v", err)
	}

	configured := NewService(newFakeStore(), testConfig("https://strava.test"), nil)
	if _, err := configured.Sync(context.Background(), "user-1"); !errors.Is(err, ErrNotConnected) {
		t.Fatalf("expected ErrNotConnected, got %v", err)
	}
}

func TestSyncFiltersCardioAndPersistsSummary(t *testing.T) {
	var gotAuth string
	var gotQuery url.Values
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path != "/api/v3/athlete/activities" {
			http.NotFound(w, r)
			return
		}
		gotAuth = r.Header.Get("Authorization")
		gotQuery = r.URL.Query()
		_ = json.NewEncoder(w).Encode([]map[string]any{
			{"id": 1, "name": "Corrida", "type": "Run", "sport_type": "Run", "start_date_local": "2026-12-19T07:00:00Z", "moving_time": 1500},
			{"id": 2, "name": "Musculação", "type": "WeightTraining", "sport_type": "WeightTraining", "start_date_local": "2026-12-19T08:00:00Z", "moving_time": 3600},
			{"id": 3, "name": "Pedal", "type": "Ride", "start_date_local": "2026-12-20T23:30:00Z", "moving_time": 100},
			{"id": 4, "name": "Sem tempo", "type": "Run", "start_date_local": "2026-12-20T10:00:00Z", "moving_time": 0},
			{"id": 5, "name": "Outro", "type": "Workout", "sport_type": "Workout", "start_date_local": "2026-12-20T10:00:00Z", "moving_time": 600},
			{"id": 6, "name": "Yoga", "type": "Yoga", "sport_type": "Yoga", "start_date_local": "2026-12-20T10:00:00Z", "moving_time": 600},
		})
	}))
	defer server.Close()

	store := newFakeStore()
	store.connection = encryptedConnection(t, "access-token", "refresh-token", testFixedNow.Add(time.Hour))
	store.applyResult = SyncResult{
		Imported:          2,
		TotalSynced:       2,
		DatesAffected:     []string{"2026-12-19", "2026-12-20"},
		TotalStravaCardio: 26.67,
	}
	service := NewService(store, testConfig(server.URL), nil)
	service.now = func() time.Time { return testFixedNow }

	result, err := service.Sync(context.Background(), "user-1")
	if err != nil {
		t.Fatalf("Sync: %v", err)
	}
	if result.Imported != 2 || len(result.DatesAffected) != 2 || result.TotalStravaCardio != 26.67 {
		t.Fatalf("unexpected result: %+v", result)
	}
	if gotAuth != "Bearer access-token" {
		t.Fatalf("unexpected auth header: %q", gotAuth)
	}
	if gotQuery.Get("per_page") != "100" || gotQuery.Get("page") != "1" {
		t.Fatalf("unexpected query: %v", gotQuery)
	}
	wantAfter := testFixedNow.Add(-30 * 24 * time.Hour).Unix()
	if gotQuery.Get("after") != fmt.Sprintf("%d", wantAfter) {
		t.Fatalf("unexpected after: %s want %d", gotQuery.Get("after"), wantAfter)
	}
	if len(store.applied) != 2 {
		t.Fatalf("expected 2 cardio records, got %+v", store.applied)
	}
	if store.applied[0].StravaActivityID != 1 || store.applied[0].ActivityDate != "2026-12-19" || store.applied[0].Minutes != 25 {
		t.Fatalf("unexpected first record: %+v", store.applied[0])
	}
	if store.applied[1].StravaActivityID != 3 || store.applied[1].ActivityType != "Ride" ||
		store.applied[1].ActivityDate != "2026-12-20" || store.applied[1].Minutes != 1.67 {
		t.Fatalf("unexpected second record: %+v", store.applied[1])
	}
	if store.connection.LastSyncedAt == nil || !store.connection.LastSyncedAt.Equal(testFixedNow) {
		t.Fatalf("lastSyncedAt not updated: %v", store.connection.LastSyncedAt)
	}
	if len(store.deletedConnections) != 0 {
		t.Fatalf("connection should not be deleted: %v", store.deletedConnections)
	}
}

func TestSyncRefreshesExpiredTokenAndPersistsEncryptedTokens(t *testing.T) {
	refreshes := 0
	var refreshForm url.Values
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/oauth/token":
			_ = r.ParseForm()
			refreshForm = r.PostForm
			refreshes++
			_ = json.NewEncoder(w).Encode(map[string]any{
				"access_token":  "new-access",
				"refresh_token": "new-refresh",
				"expires_at":    testFixedNow.Add(6 * time.Hour).Unix(),
				"scope":         "activity:read_all",
			})
		case "/api/v3/athlete/activities":
			if r.Header.Get("Authorization") != "Bearer new-access" {
				t.Errorf("unexpected access token header: %s", r.Header.Get("Authorization"))
			}
			_ = json.NewEncoder(w).Encode([]map[string]any{})
		default:
			http.NotFound(w, r)
		}
	}))
	defer server.Close()

	store := newFakeStore()
	store.connection = encryptedConnection(t, "old-access", "old-refresh", testFixedNow.Add(-time.Minute))
	service := NewService(store, testConfig(server.URL), nil)
	service.now = func() time.Time { return testFixedNow }

	if _, err := service.Sync(context.Background(), "user-1"); err != nil {
		t.Fatalf("Sync: %v", err)
	}
	if refreshes != 1 {
		t.Fatalf("expected 1 refresh, got %d", refreshes)
	}
	if refreshForm.Get("grant_type") != "refresh_token" || refreshForm.Get("refresh_token") != "old-refresh" ||
		refreshForm.Get("client_id") != "client-id" || refreshForm.Get("client_secret") != "client-secret" {
		t.Fatalf("unexpected refresh form: %v", refreshForm)
	}
	if store.savedConnections < 2 {
		t.Fatalf("expected connection saved after refresh and after sync, got %d", store.savedConnections)
	}
	cipher := mustCipher(t)
	access, err := cipher.Decrypt(store.connection.AccessToken)
	if err != nil || access != "new-access" {
		t.Fatalf("new access token not persisted encrypted: %q, %v", access, err)
	}
	refresh, err := cipher.Decrypt(store.connection.RefreshToken)
	if err != nil || refresh != "new-refresh" {
		t.Fatalf("new refresh token not persisted encrypted: %q, %v", refresh, err)
	}
	if !store.connection.TokenExpiresAt.Equal(testFixedNow.Add(6 * time.Hour)) {
		t.Fatalf("token expiry not updated: %v", store.connection.TokenExpiresAt)
	}
	if store.connection.LastSyncedAt == nil || !store.connection.LastSyncedAt.Equal(testFixedNow) {
		t.Fatalf("lastSyncedAt not updated: %v", store.connection.LastSyncedAt)
	}
}

func TestSyncRefreshRejectedClearsConnection(t *testing.T) {
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path == "/oauth/token" {
			w.WriteHeader(http.StatusUnauthorized)
			return
		}
		http.NotFound(w, r)
	}))
	defer server.Close()

	store := newFakeStore()
	store.connection = encryptedConnection(t, "old-access", "old-refresh", testFixedNow.Add(-time.Minute))
	service := NewService(store, testConfig(server.URL), nil)
	service.now = func() time.Time { return testFixedNow }

	if _, err := service.Sync(context.Background(), "user-1"); !errors.Is(err, ErrReconnectRequired) {
		t.Fatalf("expected ErrReconnectRequired, got %v", err)
	}
	if len(store.deletedConnections) != 1 || store.deletedConnections[0] != "user-1" {
		t.Fatalf("connection should be cleared: %v", store.deletedConnections)
	}
	if store.applyCalls != 0 {
		t.Fatalf("ApplySync should not run, got %d calls", store.applyCalls)
	}
}

func TestSyncActivitiesUnauthorizedClearsConnection(t *testing.T) {
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.WriteHeader(http.StatusUnauthorized)
	}))
	defer server.Close()

	store := newFakeStore()
	store.connection = encryptedConnection(t, "access", "refresh", testFixedNow.Add(time.Hour))
	service := NewService(store, testConfig(server.URL), nil)
	service.now = func() time.Time { return testFixedNow }

	if _, err := service.Sync(context.Background(), "user-1"); !errors.Is(err, ErrReconnectRequired) {
		t.Fatalf("expected ErrReconnectRequired, got %v", err)
	}
	if len(store.deletedConnections) != 1 {
		t.Fatalf("expected connection to be cleared: %v", store.deletedConnections)
	}
	if store.applyCalls != 0 {
		t.Fatalf("ApplySync should not run")
	}
}

func TestSyncRateLimited(t *testing.T) {
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.WriteHeader(http.StatusTooManyRequests)
	}))
	defer server.Close()

	store := newFakeStore()
	store.connection = encryptedConnection(t, "access", "refresh", testFixedNow.Add(time.Hour))
	service := NewService(store, testConfig(server.URL), nil)
	service.now = func() time.Time { return testFixedNow }

	if _, err := service.Sync(context.Background(), "user-1"); !errors.Is(err, ErrRateLimited) {
		t.Fatalf("expected ErrRateLimited, got %v", err)
	}
	if len(store.deletedConnections) != 0 {
		t.Fatal("rate limit should not clear connection")
	}
	if store.applyCalls != 0 {
		t.Fatal("ApplySync should not run")
	}
}

func TestSyncNetworkErrorMapsToUpstream(t *testing.T) {
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {}))
	baseURL := server.URL
	server.Close()

	store := newFakeStore()
	store.connection = encryptedConnection(t, "access", "refresh", testFixedNow.Add(time.Hour))
	service := NewService(store, testConfig(baseURL), nil)
	service.now = func() time.Time { return testFixedNow }

	if _, err := service.Sync(context.Background(), "user-1"); !errors.Is(err, ErrUpstream) {
		t.Fatalf("expected ErrUpstream, got %v", err)
	}
	if len(store.deletedConnections) != 0 {
		t.Fatal("network error should not clear connection")
	}
}

func TestSyncPaginationAndDedupe(t *testing.T) {
	pages := make([]string, 0, 2)
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		page := r.URL.Query().Get("page")
		pages = append(pages, page)
		switch page {
		case "1":
			items := make([]map[string]any, 0, 100)
			for i := 1; i <= 100; i++ {
				items = append(items, map[string]any{
					"id": i, "name": "Corrida", "type": "Run", "sport_type": "Run",
					"start_date_local": "2026-12-19T07:00:00Z", "moving_time": 60,
				})
			}
			_ = json.NewEncoder(w).Encode(items)
		case "2":
			// Duplicate id from page 1 must be deduped (last wins).
			_ = json.NewEncoder(w).Encode([]map[string]any{
				{"id": 1, "name": "Corrida atualizada", "type": "Run", "sport_type": "Run",
					"start_date_local": "2026-12-19T07:00:00Z", "moving_time": 120},
				{"id": 101, "name": "Trilha", "type": "Hike", "sport_type": "Hike",
					"start_date_local": "2026-12-20T08:00:00Z", "moving_time": 600},
			})
		default:
			t.Errorf("unexpected page requested: %s", page)
			_ = json.NewEncoder(w).Encode([]map[string]any{})
		}
	}))
	defer server.Close()

	store := newFakeStore()
	store.connection = encryptedConnection(t, "access", "refresh", testFixedNow.Add(time.Hour))
	service := NewService(store, testConfig(server.URL), nil)
	service.now = func() time.Time { return testFixedNow }

	if _, err := service.Sync(context.Background(), "user-1"); err != nil {
		t.Fatalf("Sync: %v", err)
	}
	if len(pages) != 2 || pages[0] != "1" || pages[1] != "2" {
		t.Fatalf("unexpected pages requested: %v", pages)
	}
	if len(store.applied) != 101 {
		t.Fatalf("expected 101 deduped records, got %d", len(store.applied))
	}
	if store.applied[0].StravaActivityID != 1 || store.applied[0].Minutes != 2 || store.applied[0].Name != "Corrida atualizada" {
		t.Fatalf("last duplicate should win: %+v", store.applied[0])
	}
}

func TestSyncUsesDecryptFailureAsReconnect(t *testing.T) {
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {}))
	defer server.Close()

	store := newFakeStore()
	store.connection = &stravaschema.StravaConnection{
		UserID:         "user-1",
		AccessToken:    "not-encrypted",
		RefreshToken:   "not-encrypted",
		TokenExpiresAt: testFixedNow.Add(time.Hour),
	}
	service := NewService(store, testConfig(server.URL), nil)
	service.now = func() time.Time { return testFixedNow }

	if _, err := service.Sync(context.Background(), "user-1"); !errors.Is(err, ErrReconnectRequired) {
		t.Fatalf("expected ErrReconnectRequired, got %v", err)
	}
	if store.applyCalls != 0 {
		t.Fatal("ApplySync should not run")
	}
}

func TestDisconnectDelegatesToStore(t *testing.T) {
	store := newFakeStore()
	service := NewService(store, testConfig("https://strava.test"), nil)
	if err := service.Disconnect(context.Background(), "user-1"); err != nil {
		t.Fatalf("Disconnect: %v", err)
	}
	if len(store.disconnected) != 1 || store.disconnected[0] != "user-1" {
		t.Fatalf("unexpected disconnected users: %v", store.disconnected)
	}
}

func TestReturnURL(t *testing.T) {
	service := NewService(newFakeStore(), testConfig("https://strava.test"), nil)
	if got := service.ReturnURL("connected"); got != "https://app.example.com/app/fitness/?strava=connected" {
		t.Fatalf("unexpected return url: %s", got)
	}
	if got := service.ReturnURL("error"); got != "https://app.example.com/app/fitness/?strava=error" {
		t.Fatalf("unexpected return url: %s", got)
	}

	relative := NewService(newFakeStore(), Config{ReturnPath: "/custom/path"}, nil)
	if got := relative.ReturnURL("connected"); got != "/custom/path?strava=connected" {
		t.Fatalf("unexpected relative return url: %s", got)
	}
}

func TestConfigFromEnvDefaults(t *testing.T) {
	t.Setenv("SERVER_URL", "https://app.example.com/")
	t.Setenv("STRAVA_CLIENT_ID", " cid ")
	t.Setenv("STRAVA_CLIENT_SECRET", "secret")
	t.Setenv("STRAVA_REDIRECT_URI", "")
	t.Setenv("STRAVA_RETURN_PATH", "")
	t.Setenv("STRAVA_SYNC_DAYS", "")
	t.Setenv("STRAVA_API_BASE_URL", "")
	t.Setenv("STRAVA_OAUTH_BASE_URL", "")
	t.Setenv("STRAVA_TOKEN_ENCRYPTION_KEY", testKey)

	cfg := ConfigFromEnv()
	if cfg.ClientID != "cid" || cfg.ClientSecret != "secret" {
		t.Fatalf("unexpected credentials: %+v", cfg)
	}
	if cfg.RedirectURI != "https://app.example.com/fitness/strava/callback" {
		t.Fatalf("unexpected redirect: %s", cfg.RedirectURI)
	}
	if cfg.ReturnPath != "/app/fitness/" || cfg.SyncDays != 30 {
		t.Fatalf("unexpected defaults: %+v", cfg)
	}
	if cfg.APIBaseURL != defaultAPIBaseURL || cfg.OAuthBaseURL != defaultOAuthBaseURL {
		t.Fatalf("unexpected base urls: %+v", cfg)
	}
}

func TestConfigFromEnvOverridesAndCaps(t *testing.T) {
	t.Setenv("SERVER_URL", "https://app.example.com")
	t.Setenv("STRAVA_REDIRECT_URI", "https://custom/callback")
	t.Setenv("STRAVA_RETURN_PATH", "/custom")
	t.Setenv("STRAVA_SYNC_DAYS", "9999")
	t.Setenv("STRAVA_API_BASE_URL", "http://localhost:1/api/v3")
	t.Setenv("STRAVA_OAUTH_BASE_URL", "http://localhost:1/oauth")

	cfg := ConfigFromEnv()
	if cfg.RedirectURI != "https://custom/callback" || cfg.ReturnPath != "/custom" {
		t.Fatalf("overrides not applied: %+v", cfg)
	}
	if cfg.SyncDays != maxSyncDays {
		t.Fatalf("sync days should be capped at %d, got %d", maxSyncDays, cfg.SyncDays)
	}
	if cfg.APIBaseURL != "http://localhost:1/api/v3" || cfg.OAuthBaseURL != "http://localhost:1/oauth" {
		t.Fatalf("base url overrides not applied: %+v", cfg)
	}
}
