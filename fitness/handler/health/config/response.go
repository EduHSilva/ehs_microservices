package config

import (
	"health/schemas/config"
	"math"
	"time"
)

type UserConfigResponse struct {
	ID           uint    `json:"id"`
	ShowCreatine bool    `json:"showCreatine"`
	DailyCardio  float64 `json:"dailyCardio"`
	ShowWorkout  bool    `json:"showWorkout"`
}

func ConvertUserConfigToUserConfigResponse(userConfig *config.UserConfig, locale any) UserConfigResponse {
	return UserConfigResponse{
		ID:           userConfig.ID,
		ShowCreatine: userConfig.ShowCreatine,
		DailyCardio:  userConfig.DailyCardio,
		ShowWorkout:  userConfig.ShowWorkout,
	}
}

type HistoryResponse struct {
	ID        uint   `json:"id"`
	EventDate string `json:"eventDate"`
	Creatine  bool   `json:"creatine"`
	// Cardio is the displayed total: manualCardio + stravaCardio.
	Cardio       float64 `json:"cardio"`
	ManualCardio float64 `json:"manualCardio"`
	StravaCardio float64 `json:"stravaCardio"`
	Trained      bool    `json:"trained"`
}

func ConvertHistoryToHistoryResponse(history *config.History) HistoryResponse {
	manual := history.Cardio
	strava := history.StravaCardio
	return HistoryResponse{
		ID:           history.ID,
		EventDate:    time.Time(history.EventDate).Format("2006-01-02"),
		Creatine:     history.Creatine,
		Cardio:       math.Round((manual+strava)*100) / 100,
		ManualCardio: manual,
		StravaCardio: strava,
		Trained:      history.Trained,
	}
}
