package strava

import (
	"math"
	"strings"
	"time"

	integration "health/integration/strava"
)

const activityDateLayout = "2006-01-02"

// cardioTypes is the explicit whitelist of Strava activity/sport types counted
// as cardio. Strength/weight training, yoga, pilates, workout, crossfit,
// meditation, mobility and any unknown type are intentionally ignored.
var cardioTypes = map[string]bool{
	"Run":               true,
	"TrailRun":          true,
	"VirtualRun":        true,
	"Ride":              true,
	"MountainBikeRide":  true,
	"GravelRide":        true,
	"VirtualRide":       true,
	"EBikeRide":         true,
	"EMountainBikeRide": true,
	"Handcycle":         true,
	"Velomobile":        true,
	"Wheelchair":        true,
	"Walk":              true,
	"Hike":              true,
	"Swim":              true,
	"Elliptical":        true,
	"StairStepper":      true,
	"Rowing":            true,
	"Kayaking":          true,
	"Canoeing":          true,
	"HIIT":              true,
	"RockClimbing":      true,
	"Snowshoe":          true,
	"NordicSki":         true,
	"BackcountrySki":    true,
	"RollerSki":         true,
	"InlineSkate":       true,
}

// IsCardio reports whether the activity is cardio, preferring sport_type and
// falling back to type when sport_type is absent.
func IsCardio(sportType, activityType string) bool {
	candidate := strings.TrimSpace(sportType)
	if candidate == "" {
		candidate = strings.TrimSpace(activityType)
	}
	return cardioTypes[candidate]
}

// ActivityTypeOf returns the Strava type stored for an activity (sport_type
// preferred, type as fallback).
func ActivityTypeOf(sportType, activityType string) string {
	candidate := strings.TrimSpace(sportType)
	if candidate == "" {
		candidate = strings.TrimSpace(activityType)
	}
	return candidate
}

// ActivityDate takes the local calendar date from Strava's start_date_local
// string (first 10 chars). It never converts timezones, so the activity stays
// on the athlete's local day regardless of the server timezone.
func ActivityDate(startDateLocal string) (string, bool) {
	raw := strings.TrimSpace(startDateLocal)
	if len(raw) < len(activityDateLayout) {
		return "", false
	}
	date := raw[:len(activityDateLayout)]
	if _, err := time.Parse(activityDateLayout, date); err != nil {
		return "", false
	}
	return date, true
}

// MinutesFromSeconds converts Strava moving_time (seconds) to minutes rounded
// to two decimals.
func MinutesFromSeconds(seconds float64) float64 {
	return math.Round((seconds/60)*100) / 100
}

// ActivityRecord is the normalized cardio activity stored/synced for a user.
type ActivityRecord struct {
	StravaActivityID int64
	ActivityType     string
	Name             string
	ActivityDate     string
	Minutes          float64
}

// MapActivity normalizes a Strava activity into an ActivityRecord. The second
// value is false when the activity is not cardio, has an invalid date or has no
// positive moving time.
func MapActivity(activity integration.AthleteActivity) (ActivityRecord, bool) {
	if activity.ID <= 0 || !IsCardio(activity.SportType, activity.Type) {
		return ActivityRecord{}, false
	}
	date, ok := ActivityDate(activity.StartDateLocal)
	if !ok {
		return ActivityRecord{}, false
	}
	if activity.MovingTime <= 0 {
		return ActivityRecord{}, false
	}
	minutes := MinutesFromSeconds(activity.MovingTime)
	if minutes <= 0 {
		return ActivityRecord{}, false
	}
	return ActivityRecord{
		StravaActivityID: activity.ID,
		ActivityType:     ActivityTypeOf(activity.SportType, activity.Type),
		Name:             truncate(activity.Name, 255),
		ActivityDate:     date,
		Minutes:          minutes,
	}, true
}

// DedupeActivityRecords keeps one record per strava_activity_id (last wins),
// preserving the first occurrence order.
func DedupeActivityRecords(records []ActivityRecord) []ActivityRecord {
	positions := make(map[int64]int, len(records))
	result := make([]ActivityRecord, 0, len(records))
	for _, record := range records {
		if position, exists := positions[record.StravaActivityID]; exists {
			result[position] = record
			continue
		}
		positions[record.StravaActivityID] = len(result)
		result = append(result, record)
	}
	return result
}

func truncate(value string, limit int) string {
	value = strings.TrimSpace(value)
	runes := []rune(value)
	if len(runes) <= limit {
		return value
	}
	return string(runes[:limit])
}

func roundMinutes(value float64) float64 {
	return math.Round(value*100) / 100
}
