package strava

import (
	"strings"
	"testing"
	"time"

	integration "health/integration/strava"
)

func TestIsCardioWhitelist(t *testing.T) {
	allowed := []string{
		"Run", "TrailRun", "VirtualRun", "Ride", "MountainBikeRide", "GravelRide",
		"VirtualRide", "EBikeRide", "EMountainBikeRide", "Handcycle", "Velomobile",
		"Wheelchair", "Walk", "Hike", "Swim", "Elliptical", "StairStepper", "Rowing",
		"Kayaking", "Canoeing", "HIIT", "RockClimbing", "Snowshoe", "NordicSki",
		"BackcountrySki", "RollerSki", "InlineSkate",
	}
	for _, sportType := range allowed {
		if !IsCardio(sportType, "") {
			t.Errorf("expected %s to be cardio", sportType)
		}
	}

	excluded := []string{
		"WeightTraining", "Workout", "Yoga", "Pilates", "Crossfit", "Meditation",
		"Mobility", "Golf", "Soccer", "Tennis", "Badminton", "AlpineSki", "Snowboard",
		"", "Unknown",
	}
	for _, sportType := range excluded {
		if IsCardio(sportType, "") {
			t.Errorf("expected %s to be ignored", sportType)
		}
	}
}

func TestIsCardioPrefersSportTypeFallsBackToType(t *testing.T) {
	if !IsCardio("TrailRun", "Run") {
		t.Error("sport_type TrailRun should count")
	}
	if !IsCardio("", "Ride") {
		t.Error("empty sport_type should fall back to type Ride")
	}
	if IsCardio("WeightTraining", "Workout") {
		t.Error("strength training must be excluded")
	}
	if IsCardio("Yoga", "Run") {
		t.Error("sport_type takes precedence; unknown sport_type must not use type fallback")
	}
}

func TestActivityDateUsesLocalStringWithoutTimezoneConversion(t *testing.T) {
	cases := map[string]string{
		"2026-12-19T07:00:00Z":      "2026-12-19",
		"2026-12-19T23:59:59-05:00": "2026-12-19",
		"2026-12-20T00:10:00+14:00": "2026-12-20",
		"2026-01-01T00:00:00":       "2026-01-01",
	}
	for input, expected := range cases {
		date, ok := ActivityDate(input)
		if !ok || date != expected {
			t.Errorf("ActivityDate(%q) = %q, %v; want %q", input, date, ok, expected)
		}
	}

	invalid := []string{"", "short", "2026-13-01T00:00:00Z", "2026-02-30T10:00:00Z", "not-a-date"}
	for _, input := range invalid {
		if _, ok := ActivityDate(input); ok {
			t.Errorf("ActivityDate(%q) should be invalid", input)
		}
	}
}

func TestActivityDateIndependentOfServerTimezone(t *testing.T) {
	original := time.Local
	defer func() { time.Local = original }()

	for _, zone := range []string{"UTC", "Pacific/Kiritimati", "Pacific/Pago_Pago"} {
		loc, err := time.LoadLocation(zone)
		if err != nil {
			continue
		}
		time.Local = loc
		date, ok := ActivityDate("2026-12-19T00:05:00-03:00")
		if !ok || date != "2026-12-19" {
			t.Fatalf("zone %s changed date extraction: %q, %v", zone, date, ok)
		}
	}
}

func TestMinutesFromSecondsRounding(t *testing.T) {
	cases := []struct {
		seconds  float64
		expected float64
	}{
		{60, 1},
		{90, 1.5},
		{100, 1.67},
		{59, 0.98},
		{1500, 25},
		{3601, 60.02},
	}
	for _, testCase := range cases {
		if got := MinutesFromSeconds(testCase.seconds); got != testCase.expected {
			t.Errorf("MinutesFromSeconds(%v) = %v; want %v", testCase.seconds, got, testCase.expected)
		}
	}
}

func TestMapActivity(t *testing.T) {
	record, ok := MapActivity(integration.AthleteActivity{
		ID:             10,
		Name:           "  Corrida no parque  ",
		Type:           "Run",
		SportType:      "TrailRun",
		StartDateLocal: "2026-12-19T07:00:00Z",
		MovingTime:     1500,
	})
	if !ok {
		t.Fatal("expected activity to map")
	}
	if record.StravaActivityID != 10 || record.ActivityType != "TrailRun" ||
		record.Name != "Corrida no parque" || record.ActivityDate != "2026-12-19" || record.Minutes != 25 {
		t.Fatalf("unexpected record: %+v", record)
	}

	cases := []integration.AthleteActivity{
		{ID: 0, Type: "Run", StartDateLocal: "2026-12-19T07:00:00Z", MovingTime: 600},
		{ID: 1, Type: "WeightTraining", StartDateLocal: "2026-12-19T07:00:00Z", MovingTime: 600},
		{ID: 2, Type: "Run", StartDateLocal: "invalid", MovingTime: 600},
		{ID: 3, Type: "Run", StartDateLocal: "2026-12-19T07:00:00Z", MovingTime: 0},
	}
	for _, activity := range cases {
		if _, ok := MapActivity(activity); ok {
			t.Errorf("activity %+v should be ignored", activity)
		}
	}
}

func TestMapActivityTruncatesLongName(t *testing.T) {
	longName := strings.Repeat("a", 400)
	record, ok := MapActivity(integration.AthleteActivity{
		ID:             1,
		Name:           longName,
		Type:           "Ride",
		StartDateLocal: "2026-12-19T07:00:00Z",
		MovingTime:     60,
	})
	if !ok {
		t.Fatal("expected activity to map")
	}
	if len([]rune(record.Name)) != 255 {
		t.Fatalf("expected name truncated to 255 runes, got %d", len([]rune(record.Name)))
	}
}

func TestDedupeActivityRecordsLastWins(t *testing.T) {
	records := []ActivityRecord{
		{StravaActivityID: 1, Minutes: 10, ActivityDate: "2026-12-19"},
		{StravaActivityID: 2, Minutes: 20, ActivityDate: "2026-12-19"},
		{StravaActivityID: 1, Minutes: 30, ActivityDate: "2026-12-20"},
	}
	result := DedupeActivityRecords(records)
	if len(result) != 2 {
		t.Fatalf("expected 2 records, got %d", len(result))
	}
	if result[0].StravaActivityID != 1 || result[0].Minutes != 30 || result[0].ActivityDate != "2026-12-20" {
		t.Fatalf("unexpected first record: %+v", result[0])
	}
	if result[1].StravaActivityID != 2 || result[1].Minutes != 20 {
		t.Fatalf("unexpected second record: %+v", result[1])
	}
}
