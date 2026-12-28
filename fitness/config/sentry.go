package config

import (
	"fmt"
	"os"
	"strconv"
	"strings"

	"github.com/getsentry/sentry-go"
)

func InitSentry() {
	err := sentry.Init(sentry.ClientOptions{
		Dsn:              strings.TrimSpace(os.Getenv("SENTRY_DSN")),
		Environment:      envOr("SENTRY_ENVIRONMENT", "development"),
		Release:          sentryRelease(),
		EnableTracing:    true,
		TracesSampleRate: sentrySampleRate(),
	})
	if err != nil {
		NewLogger("sentry").ErrF("sentry initialization failed: %v", err)
	}
}

func sentryRelease() string {
	if release := strings.TrimSpace(os.Getenv("SENTRY_RELEASE")); release != "" {
		return release
	}
	return fmt.Sprintf("ehs-microservices-fitness@%s+%s", envOr("APP_VERSION", "dev"), envOr("GIT_COMMIT", "unknown"))
}

func sentrySampleRate() float64 {
	if raw := strings.TrimSpace(os.Getenv("SENTRY_TRACES_SAMPLE_RATE")); raw != "" {
		if rate, err := strconv.ParseFloat(raw, 64); err == nil {
			return rate
		}
	}
	return 1.0
}

func envOr(name, fallback string) string {
	if value := strings.TrimSpace(os.Getenv(name)); value != "" {
		return value
	}
	return fallback
}
