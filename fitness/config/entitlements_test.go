package config

import (
	"os"
	"testing"
	"time"
)

func clearEnv(t *testing.T, names ...string) {
	t.Helper()
	for _, name := range names {
		original, existed := os.LookupEnv(name)
		if err := os.Unsetenv(name); err != nil {
			t.Fatalf("unset %s: %v", name, err)
		}
		nameCopy, originalCopy, existedCopy := name, original, existed
		t.Cleanup(func() {
			if existedCopy {
				_ = os.Setenv(nameCopy, originalCopy)
			} else {
				_ = os.Unsetenv(nameCopy)
			}
		})
	}
}

func TestPaymentsServiceURLDefaultAndEmpty(t *testing.T) {
	clearEnv(t, paymentsServiceURLEnv)
	if got := PaymentsServiceURL(); got != defaultPaymentsServiceURL {
		t.Fatalf("unset should default to %q, got %q", defaultPaymentsServiceURL, got)
	}

	t.Setenv(paymentsServiceURLEnv, "")
	if got := PaymentsServiceURL(); got != "" {
		t.Fatalf("explicit empty should disable integration, got %q", got)
	}

	t.Setenv(paymentsServiceURLEnv, " http://payments:8282 ")
	if got := PaymentsServiceURL(); got != "http://payments:8282" {
		t.Fatalf("expected trimmed URL, got %q", got)
	}
}

func TestEntitlementsEnvDefaults(t *testing.T) {
	clearEnv(t, entitlementsTimeoutEnv, entitlementsCacheTTLEnv, entitlementsStaleTTLEnv, entitlementsMaxEntriesEnv)

	if got := EntitlementsTimeout(); got != 3*time.Second {
		t.Fatalf("timeout default: %s", got)
	}
	if got := EntitlementsCacheTTL(); got != 60*time.Second {
		t.Fatalf("cache TTL default: %s", got)
	}
	if got := EntitlementsStaleTTL(); got != 24*time.Hour {
		t.Fatalf("stale TTL default: %s", got)
	}
	if got := EntitlementsMaxEntries(); got != 10000 {
		t.Fatalf("max entries default: %d", got)
	}
}

func TestEntitlementsEnvCustomAndInvalid(t *testing.T) {
	t.Setenv(entitlementsTimeoutEnv, "5")
	t.Setenv(entitlementsCacheTTLEnv, "0")
	t.Setenv(entitlementsStaleTTLEnv, "0")
	t.Setenv(entitlementsMaxEntriesEnv, "42")
	if got := EntitlementsTimeout(); got != 5*time.Second {
		t.Fatalf("custom timeout: %s", got)
	}
	if got := EntitlementsCacheTTL(); got != 0 {
		t.Fatalf("zero cache TTL should be allowed: %s", got)
	}
	if got := EntitlementsStaleTTL(); got != 0 {
		t.Fatalf("zero stale TTL should be allowed: %s", got)
	}
	if got := EntitlementsMaxEntries(); got != 42 {
		t.Fatalf("custom max entries: %d", got)
	}

	t.Setenv(entitlementsTimeoutEnv, "0")
	t.Setenv(entitlementsCacheTTLEnv, "-1")
	t.Setenv(entitlementsStaleTTLEnv, "abc")
	t.Setenv(entitlementsMaxEntriesEnv, "0")
	if got := EntitlementsTimeout(); got != 3*time.Second {
		t.Fatalf("invalid timeout should fall back: %s", got)
	}
	if got := EntitlementsCacheTTL(); got != 60*time.Second {
		t.Fatalf("invalid cache TTL should fall back: %s", got)
	}
	if got := EntitlementsStaleTTL(); got != 24*time.Hour {
		t.Fatalf("invalid stale TTL should fall back: %s", got)
	}
	if got := EntitlementsMaxEntries(); got != 10000 {
		t.Fatalf("invalid max entries should fall back: %d", got)
	}
}
