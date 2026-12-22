package strava

import (
	"context"
	"encoding/json"
	"errors"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"

	stravaservice "health/service/strava"

	"github.com/gin-gonic/gin"
)

type fakeService struct {
	status             stravaservice.Status
	statusErr          error
	connectResult      stravaservice.ConnectResult
	connectErr         error
	callbackErr        error
	callbackInput      stravaservice.CallbackInput
	callbackCalled     bool
	syncResult         stravaservice.SyncResult
	syncErr            error
	disconnectErr      error
	lastUserID         string
	disconnectedUserID string
}

func (f *fakeService) Status(ctx context.Context, userID string) (stravaservice.Status, error) {
	f.lastUserID = userID
	return f.status, f.statusErr
}

func (f *fakeService) Connect(ctx context.Context, userID string) (stravaservice.ConnectResult, error) {
	f.lastUserID = userID
	return f.connectResult, f.connectErr
}

func (f *fakeService) Callback(ctx context.Context, input stravaservice.CallbackInput) error {
	f.callbackCalled = true
	f.callbackInput = input
	return f.callbackErr
}

func (f *fakeService) Sync(ctx context.Context, userID string) (stravaservice.SyncResult, error) {
	f.lastUserID = userID
	return f.syncResult, f.syncErr
}

func (f *fakeService) Disconnect(ctx context.Context, userID string) error {
	f.disconnectedUserID = userID
	return f.disconnectErr
}

func (f *fakeService) ReturnURL(status string) string {
	return "https://front.example/app/fitness/?strava=" + status
}

func perform(t *testing.T, method, target string, headers map[string]string, handler gin.HandlerFunc) *httptest.ResponseRecorder {
	t.Helper()
	gin.SetMode(gin.TestMode)
	engine := gin.New()
	engine.Handle(method, "/strava/status", handler)
	engine.Handle(method, "/strava/connect", handler)
	engine.Handle(method, "/strava/callback", handler)
	engine.Handle(method, "/strava/sync", handler)
	engine.Handle(method, "/strava/disconnect", handler)

	request := httptest.NewRequest(method, target, nil)
	for key, value := range headers {
		request.Header.Set(key, value)
	}
	recorder := httptest.NewRecorder()
	engine.ServeHTTP(recorder, request)
	return recorder
}

func authed() map[string]string {
	return map[string]string{"X-User-ID": "user-1"}
}

func decodeEnvelope(t *testing.T, body []byte) (string, map[string]any) {
	t.Helper()
	var envelope struct {
		Message string         `json:"message"`
		Data    map[string]any `json:"data"`
		Code    int            `json:"code"`
	}
	if err := json.Unmarshal(body, &envelope); err != nil {
		t.Fatalf("decode body %s: %v", string(body), err)
	}
	return envelope.Message, envelope.Data
}

func TestStatusHandler(t *testing.T) {
	connectedAt := time.Date(2026, 12, 20, 12, 0, 0, 0, time.UTC)
	lastSynced := connectedAt.Add(time.Hour)
	fake := &fakeService{status: stravaservice.Status{
		Configured:   true,
		Connected:    true,
		AthleteID:    42,
		AthleteName:  "Ana Silva",
		Scope:        "activity:read_all",
		ConnectedAt:  &connectedAt,
		LastSyncedAt: &lastSynced,
	}}
	SetService(fake)

	recorder := perform(t, http.MethodGet, "/strava/status", authed(), StatusHandler)
	if recorder.Code != http.StatusOK {
		t.Fatalf("status %d: %s", recorder.Code, recorder.Body.String())
	}
	_, data := decodeEnvelope(t, recorder.Body.Bytes())
	if data["configured"] != true || data["connected"] != true || data["athleteId"].(float64) != 42 ||
		data["athleteName"] != "Ana Silva" || data["connectedAt"] != "2026-12-20T12:00:00Z" ||
		data["lastSyncedAt"] != "2026-12-20T13:00:00Z" {
		t.Fatalf("unexpected status data: %v", data)
	}
	if fake.lastUserID != "user-1" {
		t.Fatalf("unexpected user id: %s", fake.lastUserID)
	}
	body := recorder.Body.String()
	for _, forbidden := range []string{"accessToken", "refreshToken", "access_token", "refresh_token"} {
		if strings.Contains(body, forbidden) {
			t.Fatalf("status response must not expose tokens: %s", body)
		}
	}
}

func TestStatusHandlerErrors(t *testing.T) {
	SetService(&fakeService{})
	if recorder := perform(t, http.MethodGet, "/strava/status", nil, StatusHandler); recorder.Code != http.StatusUnauthorized {
		t.Fatalf("missing user: expected 401, got %d", recorder.Code)
	}
	SetService(&fakeService{statusErr: errors.New("db down")})
	if recorder := perform(t, http.MethodGet, "/strava/status", authed(), StatusHandler); recorder.Code != http.StatusInternalServerError {
		t.Fatalf("service error: expected 500, got %d", recorder.Code)
	}
}

func TestConnectHandler(t *testing.T) {
	expires := time.Date(2026, 12, 20, 12, 10, 0, 0, time.UTC)
	fake := &fakeService{connectResult: stravaservice.ConnectResult{
		AuthorizeURL: "https://www.strava.com/oauth/authorize?state=abc",
		ExpiresAt:    expires,
	}}
	SetService(fake)

	recorder := perform(t, http.MethodPost, "/strava/connect", authed(), ConnectHandler)
	if recorder.Code != http.StatusOK {
		t.Fatalf("status %d: %s", recorder.Code, recorder.Body.String())
	}
	_, data := decodeEnvelope(t, recorder.Body.Bytes())
	if data["authorizeUrl"] != "https://www.strava.com/oauth/authorize?state=abc" ||
		data["expiresAt"] != "2026-12-20T12:10:00Z" {
		t.Fatalf("unexpected connect data: %v", data)
	}
}

func TestConnectHandlerErrors(t *testing.T) {
	SetService(&fakeService{})
	if recorder := perform(t, http.MethodPost, "/strava/connect", nil, ConnectHandler); recorder.Code != http.StatusUnauthorized {
		t.Fatalf("missing user: expected 401, got %d", recorder.Code)
	}

	SetService(&fakeService{connectErr: stravaservice.ErrNotConfigured})
	recorder := perform(t, http.MethodPost, "/strava/connect", authed(), ConnectHandler)
	if recorder.Code != http.StatusServiceUnavailable {
		t.Fatalf("not configured: expected 503, got %d", recorder.Code)
	}
	var body map[string]any
	_ = json.Unmarshal(recorder.Body.Bytes(), &body)
	if message, _ := body["message"].(string); !strings.Contains(strings.ToLower(message), "strava") {
		t.Fatalf("expected clear message, got %s", recorder.Body.String())
	}

	SetService(&fakeService{connectErr: errors.New("boom")})
	if recorder := perform(t, http.MethodPost, "/strava/connect", authed(), ConnectHandler); recorder.Code != http.StatusInternalServerError {
		t.Fatalf("generic error: expected 500, got %d", recorder.Code)
	}
}

func TestCallbackHandlerRedirects(t *testing.T) {
	fake := &fakeService{}
	SetService(fake)

	recorder := perform(t, http.MethodGet,
		"/strava/callback?code=abc&state=state-1&scope=activity%3Aread_all",
		nil, CallbackHandler)
	if recorder.Code != http.StatusFound {
		t.Fatalf("expected 302, got %d", recorder.Code)
	}
	if location := recorder.Header().Get("Location"); location != "https://front.example/app/fitness/?strava=connected" {
		t.Fatalf("unexpected redirect: %s", location)
	}
	if !fake.callbackCalled || fake.callbackInput.Code != "abc" || fake.callbackInput.State != "state-1" ||
		fake.callbackInput.Scope != "activity:read_all" {
		t.Fatalf("unexpected callback input: %+v", fake.callbackInput)
	}

	fake.callbackErr = stravaservice.ErrInvalidState
	recorder = perform(t, http.MethodGet,
		"/strava/callback?state=bad&error=access_denied", nil, CallbackHandler)
	if recorder.Code != http.StatusFound {
		t.Fatalf("expected 302 on error, got %d", recorder.Code)
	}
	if location := recorder.Header().Get("Location"); location != "https://front.example/app/fitness/?strava=error" {
		t.Fatalf("unexpected error redirect: %s", location)
	}
	if fake.callbackInput.Error != "access_denied" {
		t.Fatalf("error param not forwarded: %+v", fake.callbackInput)
	}
}

func TestSyncHandler(t *testing.T) {
	fake := &fakeService{syncResult: stravaservice.SyncResult{
		Imported:          3,
		Updated:           1,
		TotalSynced:       10,
		DatesAffected:     []string{"2026-12-19", "2026-12-20"},
		TotalStravaCardio: 120.5,
	}}
	SetService(fake)

	recorder := perform(t, http.MethodPost, "/strava/sync", authed(), SyncHandler)
	if recorder.Code != http.StatusOK {
		t.Fatalf("status %d: %s", recorder.Code, recorder.Body.String())
	}
	_, data := decodeEnvelope(t, recorder.Body.Bytes())
	if data["imported"].(float64) != 3 || data["updated"].(float64) != 1 ||
		data["totalSynced"].(float64) != 10 || data["totalStravaCardio"].(float64) != 120.5 {
		t.Fatalf("unexpected sync data: %v", data)
	}
	dates, ok := data["datesAffected"].([]any)
	if !ok || len(dates) != 2 || dates[0] != "2026-12-19" || dates[1] != "2026-12-20" {
		t.Fatalf("unexpected datesAffected: %v", data["datesAffected"])
	}
}

func TestSyncHandlerErrorMapping(t *testing.T) {
	cases := []struct {
		err      error
		expected int
	}{
		{stravaservice.ErrNotConfigured, http.StatusServiceUnavailable},
		{stravaservice.ErrNotConnected, http.StatusConflict},
		{stravaservice.ErrReconnectRequired, http.StatusConflict},
		{stravaservice.ErrRateLimited, http.StatusTooManyRequests},
		{stravaservice.ErrUpstream, http.StatusServiceUnavailable},
		{errors.New("unexpected"), http.StatusInternalServerError},
	}
	for _, testCase := range cases {
		SetService(&fakeService{syncErr: testCase.err})
		recorder := perform(t, http.MethodPost, "/strava/sync", authed(), SyncHandler)
		if recorder.Code != testCase.expected {
			t.Errorf("error %v: expected %d, got %d (%s)", testCase.err, testCase.expected, recorder.Code, recorder.Body.String())
		}
	}

	SetService(&fakeService{})
	if recorder := perform(t, http.MethodPost, "/strava/sync", nil, SyncHandler); recorder.Code != http.StatusUnauthorized {
		t.Fatalf("missing user: expected 401, got %d", recorder.Code)
	}
}

func TestDisconnectHandler(t *testing.T) {
	fake := &fakeService{}
	SetService(fake)

	recorder := perform(t, http.MethodDelete, "/strava/disconnect", authed(), DisconnectHandler)
	if recorder.Code != http.StatusOK {
		t.Fatalf("status %d: %s", recorder.Code, recorder.Body.String())
	}
	if fake.disconnectedUserID != "user-1" {
		t.Fatalf("disconnect was not called for user: %s", fake.disconnectedUserID)
	}
	_, data := decodeEnvelope(t, recorder.Body.Bytes())
	if data["disconnected"] != true {
		t.Fatalf("unexpected disconnect data: %v", data)
	}

	SetService(&fakeService{})
	if recorder := perform(t, http.MethodDelete, "/strava/disconnect", nil, DisconnectHandler); recorder.Code != http.StatusUnauthorized {
		t.Fatalf("missing user: expected 401, got %d", recorder.Code)
	}

	SetService(&fakeService{disconnectErr: errors.New("boom")})
	if recorder := perform(t, http.MethodDelete, "/strava/disconnect", authed(), DisconnectHandler); recorder.Code != http.StatusInternalServerError {
		t.Fatalf("service error: expected 500, got %d", recorder.Code)
	}
}
