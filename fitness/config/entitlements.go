package config

import (
	"os"
	"strconv"
	"strings"
	"time"
)

const (
	defaultPaymentsServiceURL     = "http://localhost:8282"
	defaultEntitlementsTimeout    = 3 * time.Second
	defaultEntitlementsCacheTTL   = 60 * time.Second
	defaultEntitlementsStaleTTL   = 24 * time.Hour
	defaultEntitlementsMaxEntries = 10000
	paymentsServiceURLEnv         = "PAYMENTS_SERVICE_URL"
	entitlementsTimeoutEnv        = "FITNESS_ENTITLEMENTS_TIMEOUT_SECONDS"
	entitlementsCacheTTLEnv       = "FITNESS_ENTITLEMENTS_CACHE_TTL_SECONDS"
	entitlementsStaleTTLEnv       = "FITNESS_ENTITLEMENTS_STALE_SECONDS"
	entitlementsMaxEntriesEnv     = "FITNESS_ENTITLEMENTS_MAX_ENTRIES"
)

// PaymentsServiceURL returns the base URL of the payments service. An unset
// variable falls back to the local development port; an explicitly empty value
// disables the integration (the fitness service then works as FREE).
func PaymentsServiceURL() string {
	value, ok := os.LookupEnv(paymentsServiceURLEnv)
	if !ok {
		return defaultPaymentsServiceURL
	}
	return strings.TrimSpace(value)
}

func envSecondsDuration(name string, fallback time.Duration, allowZero bool) time.Duration {
	raw := strings.TrimSpace(os.Getenv(name))
	if raw == "" {
		return fallback
	}
	seconds, err := strconv.Atoi(raw)
	if err != nil || seconds < 0 || (!allowZero && seconds == 0) {
		return fallback
	}
	return time.Duration(seconds) * time.Second
}

// EntitlementsTimeout is the HTTP timeout for entitlement lookups.
func EntitlementsTimeout() time.Duration {
	return envSecondsDuration(entitlementsTimeoutEnv, defaultEntitlementsTimeout, false)
}

// EntitlementsCacheTTL is how long a fetched entitlement stays fresh.
func EntitlementsCacheTTL() time.Duration {
	return envSecondsDuration(entitlementsCacheTTLEnv, defaultEntitlementsCacheTTL, true)
}

// EntitlementsStaleTTL is how long the last known entitlement may be reused
// while the payments service is unavailable. Zero disables stale fallback.
func EntitlementsStaleTTL() time.Duration {
	return envSecondsDuration(entitlementsStaleTTLEnv, defaultEntitlementsStaleTTL, true)
}

// EntitlementsMaxEntries caps the in-memory entitlement cache.
func EntitlementsMaxEntries() int {
	raw := strings.TrimSpace(os.Getenv(entitlementsMaxEntriesEnv))
	if raw == "" {
		return defaultEntitlementsMaxEntries
	}
	value, err := strconv.Atoi(raw)
	if err != nil || value <= 0 {
		return defaultEntitlementsMaxEntries
	}
	return value
}
