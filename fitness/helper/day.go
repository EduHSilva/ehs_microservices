package helper

import (
	"os"
	"sync"
	"time"
)

var (
	appLocationOnce sync.Once
	appLocation     *time.Location
)

// AppLocation returns the business timezone used to decide "today".
// Defaults to America/Sao_Paulo to avoid UTC day rollover for Brazilian users.
// Override with APP_TIMEZONE (IANA name, e.g. America/Sao_Paulo).
func AppLocation() *time.Location {
	appLocationOnce.Do(func() {
		name := os.Getenv("APP_TIMEZONE")
		if name == "" {
			name = "America/Sao_Paulo"
		}
		loc, err := time.LoadLocation(name)
		if err != nil {
			// Fixed -03:00 fallback (Brazil standard) when tzdata is unavailable.
			appLocation = time.FixedZone("BRT", -3*60*60)
			return
		}
		appLocation = loc
	})
	return appLocation
}

// Now returns the current time in the business timezone.
func Now() time.Time {
	return time.Now().In(AppLocation())
}

// Today returns the current date string (YYYY-MM-DD) in the business timezone.
func Today() string {
	return Now().Format("2006-01-02")
}
