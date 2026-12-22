package config

import (
	"encoding/json"
	"strings"
	"testing"
	"time"

	"health/schemas/config"

	"gorm.io/datatypes"
)

func TestConvertHistorySumsManualAndStravaCardio(t *testing.T) {
	day := time.Date(2026, 12, 20, 0, 0, 0, 0, time.UTC)
	history := &config.History{
		EventDate:    datatypes.Date(day),
		Creatine:     true,
		Cardio:       30,
		StravaCardio: 12.34,
		Trained:      true,
	}
	history.ID = 7

	response := ConvertHistoryToHistoryResponse(history)
	if response.EventDate != "2026-12-20" {
		t.Fatalf("unexpected eventDate: %s", response.EventDate)
	}
	if response.ManualCardio != 30 || response.StravaCardio != 12.34 {
		t.Fatalf("expected manual and strava preserved: %+v", response)
	}
	if response.Cardio != 42.34 {
		t.Fatalf("displayed cardio should be the sum, got %v", response.Cardio)
	}
	if !response.Creatine || !response.Trained || response.ID != 7 {
		t.Fatalf("existing fields changed: %+v", response)
	}
}

func TestConvertHistoryWithoutStravaKeepsManualCardio(t *testing.T) {
	response := ConvertHistoryToHistoryResponse(&config.History{
		EventDate: datatypes.Date(time.Date(2026, 1, 1, 0, 0, 0, 0, time.UTC)),
		Cardio:    15,
	})
	if response.Cardio != 15 || response.ManualCardio != 15 || response.StravaCardio != 0 {
		t.Fatalf("unexpected composition: %+v", response)
	}
}

func TestConvertHistoryRoundsSum(t *testing.T) {
	response := ConvertHistoryToHistoryResponse(&config.History{
		EventDate:    datatypes.Date(time.Date(2026, 1, 1, 0, 0, 0, 0, time.UTC)),
		Cardio:       10,
		StravaCardio: 1.005,
	})
	if response.Cardio != 11.01 {
		t.Fatalf("expected rounded sum 11.01, got %v", response.Cardio)
	}
}

func TestHistoryResponseJSONKeepsBackwardCompatibleFields(t *testing.T) {
	response := ConvertHistoryToHistoryResponse(&config.History{
		EventDate:    datatypes.Date(time.Date(2026, 12, 20, 0, 0, 0, 0, time.UTC)),
		Cardio:       10,
		StravaCardio: 5.5,
	})
	raw, err := json.Marshal(response)
	if err != nil {
		t.Fatalf("marshal: %v", err)
	}
	body := string(raw)
	for _, field := range []string{`"eventDate":"2026-12-20"`, `"creatine":false`, `"cardio":15.5`, `"manualCardio":10`, `"stravaCardio":5.5`, `"trained":false`} {
		if !strings.Contains(body, field) {
			t.Errorf("response JSON missing %s: %s", field, body)
		}
	}
}
