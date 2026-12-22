package strava

import (
	"context"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"strconv"
	"strings"
	"time"
)

const defaultTimeout = 10 * time.Second

// APIError is a non-2xx response from Strava. The body is intentionally not
// included so tokens or personal data never end up in logs/errors.
type APIError struct {
	StatusCode int
}

func (e *APIError) Error() string {
	return fmt.Sprintf("strava returned status %d", e.StatusCode)
}

// Athlete is the subset of the Strava athlete we persist/expose.
type Athlete struct {
	ID        int64  `json:"id"`
	FirstName string `json:"firstname"`
	LastName  string `json:"lastname"`
}

// TokenResponse is returned by both the authorization_code and refresh_token
// grants of Strava's /oauth/token endpoint.
type TokenResponse struct {
	TokenType    string  `json:"token_type"`
	AccessToken  string  `json:"access_token"`
	RefreshToken string  `json:"refresh_token"`
	ExpiresAt    int64   `json:"expires_at"`
	ExpiresIn    int64   `json:"expires_in"`
	Scope        string  `json:"scope"`
	Athlete      Athlete `json:"athlete"`
}

// Expiry resolves the token expiration time, preferring `expires_at` and
// falling back to `expires_in` relative to now.
func (t TokenResponse) Expiry(now time.Time) time.Time {
	if t.ExpiresAt > 0 {
		return time.Unix(t.ExpiresAt, 0).UTC()
	}
	if t.ExpiresIn > 0 {
		return now.Add(time.Duration(t.ExpiresIn) * time.Second).UTC()
	}
	return now.UTC()
}

// AthleteActivity is the subset of Strava's activity payload used for cardio.
type AthleteActivity struct {
	ID             int64   `json:"id"`
	Name           string  `json:"name"`
	Type           string  `json:"type"`
	SportType      string  `json:"sport_type"`
	StartDateLocal string  `json:"start_date_local"`
	MovingTime     float64 `json:"moving_time"`
}

// Client is the Strava HTTP API contract, injectable for tests.
type Client interface {
	ExchangeCode(ctx context.Context, code string) (TokenResponse, error)
	RefreshToken(ctx context.Context, refreshToken string) (TokenResponse, error)
	ListActivities(ctx context.Context, accessToken string, after time.Time, page, perPage int) ([]AthleteActivity, error)
}

type HTTPClient struct {
	apiBaseURL   string
	oauthBaseURL string
	clientID     string
	clientSecret string
	http         *http.Client
}

func NewHTTPClient(apiBaseURL, oauthBaseURL, clientID, clientSecret string, httpClient *http.Client) *HTTPClient {
	if httpClient == nil {
		httpClient = &http.Client{Timeout: defaultTimeout}
	}
	return &HTTPClient{
		apiBaseURL:   strings.TrimRight(apiBaseURL, "/"),
		oauthBaseURL: strings.TrimRight(oauthBaseURL, "/"),
		clientID:     clientID,
		clientSecret: clientSecret,
		http:         httpClient,
	}
}

func (c *HTTPClient) ExchangeCode(ctx context.Context, code string) (TokenResponse, error) {
	form := url.Values{
		"client_id":     {c.clientID},
		"client_secret": {c.clientSecret},
		"code":          {code},
		"grant_type":    {"authorization_code"},
	}
	return c.tokenRequest(ctx, form)
}

func (c *HTTPClient) RefreshToken(ctx context.Context, refreshToken string) (TokenResponse, error) {
	form := url.Values{
		"client_id":     {c.clientID},
		"client_secret": {c.clientSecret},
		"refresh_token": {refreshToken},
		"grant_type":    {"refresh_token"},
	}
	return c.tokenRequest(ctx, form)
}

func (c *HTTPClient) tokenRequest(ctx context.Context, form url.Values) (TokenResponse, error) {
	request, err := http.NewRequestWithContext(ctx, http.MethodPost, c.oauthBaseURL+"/token", strings.NewReader(form.Encode()))
	if err != nil {
		return TokenResponse{}, err
	}
	request.Header.Set("Content-Type", "application/x-www-form-urlencoded")
	request.Header.Set("Accept", "application/json")

	response, err := c.http.Do(request)
	if err != nil {
		return TokenResponse{}, err
	}
	defer response.Body.Close()

	if response.StatusCode < 200 || response.StatusCode >= 300 {
		return TokenResponse{}, &APIError{StatusCode: response.StatusCode}
	}

	var token TokenResponse
	if err := json.NewDecoder(io.LimitReader(response.Body, 1<<20)).Decode(&token); err != nil {
		return TokenResponse{}, err
	}
	return token, nil
}

func (c *HTTPClient) ListActivities(ctx context.Context, accessToken string, after time.Time, page, perPage int) ([]AthleteActivity, error) {
	query := url.Values{
		"per_page": {strconv.Itoa(perPage)},
		"page":     {strconv.Itoa(page)},
		"after":    {strconv.FormatInt(after.Unix(), 10)},
	}
	request, err := http.NewRequestWithContext(ctx, http.MethodGet, c.apiBaseURL+"/athlete/activities?"+query.Encode(), nil)
	if err != nil {
		return nil, err
	}
	request.Header.Set("Authorization", "Bearer "+accessToken)
	request.Header.Set("Accept", "application/json")

	response, err := c.http.Do(request)
	if err != nil {
		return nil, err
	}
	defer response.Body.Close()

	if response.StatusCode < 200 || response.StatusCode >= 300 {
		return nil, &APIError{StatusCode: response.StatusCode}
	}

	var activities []AthleteActivity
	if err := json.NewDecoder(io.LimitReader(response.Body, 8<<20)).Decode(&activities); err != nil {
		return nil, err
	}
	return activities, nil
}
