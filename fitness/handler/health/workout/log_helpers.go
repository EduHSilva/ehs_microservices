package workout

import (
	"fmt"
	"math"
	"strings"
	"time"

	"health/schemas/workout"
)

const (
	logDateLayout = "2006-01-02"
	// logRangeDays is the biggest interval accepted by the list endpoints,
	// matching the daily tracking history.
	logRangeDays = 366
)

// parseLogDate reads the optional day of an activity record; empty means today.
func parseLogDate(raw string, now time.Time) (time.Time, error) {
	raw = strings.TrimSpace(raw)
	if raw == "" {
		return time.Date(now.Year(), now.Month(), now.Day(), 0, 0, 0, 0, time.UTC), nil
	}
	date, err := time.Parse(logDateLayout, raw)
	if err != nil {
		return time.Time{}, fmt.Errorf("date inválida: use YYYY-MM-DD")
	}
	return date, nil
}

// futureLogDate reports whether the day is ahead of the server's current day.
func futureLogDate(date, now time.Time) bool {
	return date.Format(logDateLayout) > now.Format(logDateLayout)
}

// parseLogRange validates the inclusive interval used by the list endpoints.
func parseLogRange(fromRaw, toRaw string) (time.Time, time.Time, error) {
	fromRaw = strings.TrimSpace(fromRaw)
	toRaw = strings.TrimSpace(toRaw)
	if fromRaw == "" || toRaw == "" {
		return time.Time{}, time.Time{}, fmt.Errorf("from e to devem ser informados juntos")
	}

	from, err := time.Parse(logDateLayout, fromRaw)
	if err != nil {
		return time.Time{}, time.Time{}, fmt.Errorf("from inválido: use YYYY-MM-DD")
	}
	to, err := time.Parse(logDateLayout, toRaw)
	if err != nil {
		return time.Time{}, time.Time{}, fmt.Errorf("to inválido: use YYYY-MM-DD")
	}
	if to.Before(from) {
		return time.Time{}, time.Time{}, fmt.Errorf("to deve ser igual ou posterior a from")
	}
	if to.Sub(from) > logRangeDays*24*time.Hour {
		return time.Time{}, time.Time{}, fmt.Errorf("intervalo máximo de %d dias", logRangeDays)
	}
	return from, to, nil
}

// normalizeLoad keeps two decimals, the same precision the clients send.
func normalizeLoad(value float64) float64 {
	if value <= 0 {
		return 0
	}
	return math.Round(value*100) / 100
}

// loadChanged reports whether the effective load differs from the last known
// value. Missing load (null on the plan) and 0 mean the same thing.
func loadChanged(lastKnown, next float64) bool {
	return math.Abs(normalizeLoad(lastKnown)-normalizeLoad(next)) >= 0.005
}

// lastKnownLoad returns the baseline used to decide whether a load change must
// be stored: the last recorded change, otherwise the prescribed plan load.
func lastKnownLoad(lastChange *workout.LoadChange, prescribed float64) float64 {
	if lastChange != nil {
		return lastChange.Load
	}
	return prescribed
}
