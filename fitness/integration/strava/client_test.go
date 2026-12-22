package strava

import (
	"context"
	"encoding/json"
	"errors"
	"net/http"
	"net/http/httptest"
	"testing"
	"time"
)

func TestHTTPClientExchangeCode(t *testing.T) {
	var gotForm map[string]string
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.Method != http.MethodPost || r.URL.Path != "/oauth/token" {
			t.Errorf("unexpected request %s %s", r.Method, r.URL.Path)
		}
		if err := r.ParseForm(); err != nil {
			t.Errorf("ParseForm: %v", err)
		}
		gotForm = map[string]string{
			"grant_type":    r.PostForm.Get("grant_type"),
			"code":          r.PostForm.Get("code"),
			"client_id":     r.PostForm.Get("client_id"),
			"client_secret": r.PostForm.Get("client_secret"),
		}
		_ = json.NewEncoder(w).Encode(map[string]any{
			"access_token":  "access-1",
			"refresh_token": "refresh-1",
			"expires_at":    1700000000,
			"scope":         "activity:read_all",
			"athlete":       map[string]any{"id": 42, "firstname": "Ana", "lastname": "Silva"},
		})
	}))
	defer server.Close()

	client := NewHTTPClient(server.URL+"/api/v3", server.URL+"/oauth", "client-id", "client-secret", server.Client())
	token, err := client.ExchangeCode(context.Background(), "code-123")
	if err != nil {
		t.Fatalf("ExchangeCode: %v", err)
	}
	if gotForm["grant_type"] != "authorization_code" || gotForm["code"] != "code-123" ||
		gotForm["client_id"] != "client-id" || gotForm["client_secret"] != "client-secret" {
		t.Fatalf("unexpected form: %+v", gotForm)
	}
	if token.AccessToken != "access-1" || token.RefreshToken != "refresh-1" ||
		token.Athlete.ID != 42 || token.Athlete.FirstName != "Ana" {
		t.Fatalf("unexpected token response: %+v", token)
	}
	if !token.Expiry(time.Unix(0, 0)).Equal(time.Unix(1700000000, 0).UTC()) {
		t.Fatalf("unexpected expiry: %v", token.Expiry(time.Unix(0, 0)))
	}
}

func TestHTTPClientRefreshTokenUsesRefreshGrant(t *testing.T) {
	var gotForm map[string]string
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		_ = r.ParseForm()
		gotForm = map[string]string{
			"grant_type":    r.PostForm.Get("grant_type"),
			"refresh_token": r.PostForm.Get("refresh_token"),
			"client_id":     r.PostForm.Get("client_id"),
			"client_secret": r.PostForm.Get("client_secret"),
		}
		_ = json.NewEncoder(w).Encode(map[string]any{
			"access_token": "access-2",
			"expires_in":   3600,
		})
	}))
	defer server.Close()

	client := NewHTTPClient(server.URL+"/api/v3", server.URL+"/oauth", "cid", "csecret", server.Client())
	now := time.Date(2026, 12, 20, 12, 0, 0, 0, time.UTC)
	token, err := client.RefreshToken(context.Background(), "refresh-old")
	if err != nil {
		t.Fatalf("RefreshToken: %v", err)
	}
	if gotForm["grant_type"] != "refresh_token" || gotForm["refresh_token"] != "refresh-old" ||
		gotForm["client_id"] != "cid" || gotForm["client_secret"] != "csecret" {
		t.Fatalf("unexpected form: %+v", gotForm)
	}
	if token.AccessToken != "access-2" {
		t.Fatalf("unexpected access token: %q", token.AccessToken)
	}
	if !token.Expiry(now).Equal(now.Add(time.Hour)) {
		t.Fatalf("expires_in fallback failed: %v", token.Expiry(now))
	}
}

func TestHTTPClientListActivitiesQueryAndAuth(t *testing.T) {
	var gotQuery map[string]string
	var gotAuth string
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path != "/api/v3/athlete/activities" {
			t.Errorf("unexpected path %s", r.URL.Path)
		}
		gotAuth = r.Header.Get("Authorization")
		gotQuery = map[string]string{
			"per_page": r.URL.Query().Get("per_page"),
			"page":     r.URL.Query().Get("page"),
			"after":    r.URL.Query().Get("after"),
		}
		_ = json.NewEncoder(w).Encode([]map[string]any{
			{"id": 1, "type": "Run", "sport_type": "Run", "start_date_local": "2026-12-19T07:00:00Z", "moving_time": 600},
		})
	}))
	defer server.Close()

	client := NewHTTPClient(server.URL+"/api/v3", server.URL+"/oauth", "cid", "csecret", server.Client())
	after := time.Date(2026, 11, 20, 0, 0, 0, 0, time.UTC)
	activities, err := client.ListActivities(context.Background(), "access-token", after, 2, 100)
	if err != nil {
		t.Fatalf("ListActivities: %v", err)
	}
	if gotAuth != "Bearer access-token" {
		t.Fatalf("unexpected auth header %q", gotAuth)
	}
	if gotQuery["per_page"] != "100" || gotQuery["page"] != "2" ||
		gotQuery["after"] != "1795132800" {
		t.Fatalf("unexpected query: %+v", gotQuery)
	}
	if len(activities) != 1 || activities[0].ID != 1 || activities[0].Type != "Run" {
		t.Fatalf("unexpected activities: %+v", activities)
	}
}

func TestHTTPClientMapsStatusErrorsWithoutBody(t *testing.T) {
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.WriteHeader(http.StatusTooManyRequests)
		_, _ = w.Write([]byte(`{"message":"limit","secret":"should-not-leak"}`))
	}))
	defer server.Close()

	client := NewHTTPClient(server.URL+"/api/v3", server.URL+"/oauth", "cid", "csecret", server.Client())
	_, err := client.ListActivities(context.Background(), "token", time.Now(), 1, 100)
	var apiErr *APIError
	if !errors.As(err, &apiErr) {
		t.Fatalf("expected APIError, got %v", err)
	}
	if apiErr.StatusCode != http.StatusTooManyRequests {
		t.Fatalf("unexpected status: %d", apiErr.StatusCode)
	}
	if err.Error() != "strava returned status 429" {
		t.Fatalf("unexpected error text: %q", err.Error())
	}
}

func TestHTTPClientNetworkError(t *testing.T) {
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {}))
	baseURL := server.URL
	server.Close()

	client := NewHTTPClient(baseURL+"/api/v3", baseURL+"/oauth", "cid", "csecret", &http.Client{Timeout: time.Second})
	if _, err := client.ListActivities(context.Background(), "token", time.Now(), 1, 100); err == nil {
		t.Fatal("expected network error")
	}
	if _, err := client.ExchangeCode(context.Background(), "code"); err == nil {
		t.Fatal("expected network error")
	}
}

func TestTokenResponseExpiry(t *testing.T) {
	now := time.Date(2026, 12, 20, 12, 0, 0, 0, time.UTC)
	if got := (TokenResponse{}).Expiry(now); !got.Equal(now) {
		t.Fatalf("empty expiry should fallback to now, got %v", got)
	}
	if got := (TokenResponse{ExpiresIn: 90}).Expiry(now); !got.Equal(now.Add(90 * time.Second)) {
		t.Fatalf("unexpected expires_in expiry: %v", got)
	}
}
