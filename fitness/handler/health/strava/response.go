package strava

import (
	stravaservice "health/service/strava"
	"time"
)

type StatusResponse struct {
	Configured   bool   `json:"configured"`
	Connected    bool   `json:"connected"`
	AthleteID    int64  `json:"athleteId,omitempty"`
	AthleteName  string `json:"athleteName,omitempty"`
	Scope        string `json:"scope,omitempty"`
	ConnectedAt  string `json:"connectedAt,omitempty"`
	LastSyncedAt string `json:"lastSyncedAt,omitempty"`
}

func convertStatus(status stravaservice.Status) StatusResponse {
	response := StatusResponse{
		Configured:  status.Configured,
		Connected:   status.Connected,
		AthleteID:   status.AthleteID,
		AthleteName: status.AthleteName,
		Scope:       status.Scope,
	}
	if status.ConnectedAt != nil {
		response.ConnectedAt = status.ConnectedAt.UTC().Format(time.RFC3339)
	}
	if status.LastSyncedAt != nil {
		response.LastSyncedAt = status.LastSyncedAt.UTC().Format(time.RFC3339)
	}
	return response
}

type ConnectResponse struct {
	AuthorizeURL string `json:"authorizeUrl"`
	ExpiresAt    string `json:"expiresAt"`
}

func convertConnect(result stravaservice.ConnectResult) ConnectResponse {
	return ConnectResponse{
		AuthorizeURL: result.AuthorizeURL,
		ExpiresAt:    result.ExpiresAt.UTC().Format(time.RFC3339),
	}
}

type SyncResponse struct {
	Imported          int      `json:"imported"`
	Updated           int      `json:"updated"`
	TotalSynced       int      `json:"totalSynced"`
	DatesAffected     []string `json:"datesAffected"`
	TotalStravaCardio float64  `json:"totalStravaCardio"`
}

func convertSync(result stravaservice.SyncResult) SyncResponse {
	dates := result.DatesAffected
	if dates == nil {
		dates = []string{}
	}
	return SyncResponse{
		Imported:          result.Imported,
		Updated:           result.Updated,
		TotalSynced:       result.TotalSynced,
		DatesAffected:     dates,
		TotalStravaCardio: result.TotalStravaCardio,
	}
}
