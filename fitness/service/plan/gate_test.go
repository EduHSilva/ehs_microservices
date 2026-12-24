package plan

import (
	"errors"
	"strings"
	"testing"

	"health/helper"
	"health/integration/entitlements"
)

func freePlan(string) entitlements.FitnessPlan {
	return entitlements.FreeFitnessPlan()
}

func paidUnlimitedPlan(string) entitlements.FitnessPlan {
	return entitlements.FitnessPlan{Plan: entitlements.PlanPay, UnlimitedStudents: true, UnlimitedLibrary: true}
}

func TestCheckActiveStudentsFreeLimit(t *testing.T) {
	restore := SetPlanProviderForTests(freePlan)
	defer restore()

	if exceeded := CheckActiveStudents("pro-1", false, 9); exceeded != nil {
		t.Fatalf("9 active students should be allowed, got %+v", exceeded)
	}
	exceeded := CheckActiveStudents("pro-1", false, 10)
	if exceeded == nil {
		t.Fatal("10 active students should reach the free limit")
	}
	if exceeded.Feature != helper.PlanFeatureActiveStudents || exceeded.Limit != 10 || exceeded.Current != 10 {
		t.Fatalf("unexpected exceeded data: %+v", exceeded)
	}
	if !strings.Contains(exceeded.Message, "alunos ativos") || !strings.Contains(exceeded.Message, "10") {
		t.Fatalf("message should be friendly pt-BR with the limit: %q", exceeded.Message)
	}
	var asError error = exceeded
	if !errors.As(asError, &exceeded) {
		t.Fatal("LimitExceeded must work with errors.As")
	}
	if over := CheckActiveStudents("pro-1", false, 15); over == nil || over.Current != 15 || over.Limit != 10 {
		t.Fatalf("current above limit should report current and limit: %+v", over)
	}
}

func TestCheckActiveStudentsPaidAndAdmin(t *testing.T) {
	calls := 0
	restore := SetPlanProviderForTests(func(string) entitlements.FitnessPlan {
		calls++
		return paidUnlimitedPlan("")
	})
	defer restore()

	if exceeded := CheckActiveStudents("pro-1", false, 500); exceeded != nil {
		t.Fatalf("paid plan should be unlimited: %+v", exceeded)
	}
	if calls != 1 {
		t.Fatalf("expected provider to be called once, got %d", calls)
	}

	// ADMIN bypasses without consulting the provider.
	calls = 0
	restoreAdmin := SetPlanProviderForTests(func(string) entitlements.FitnessPlan {
		t.Fatal("provider must not be called for ADMIN")
		return freePlan("")
	})
	defer restoreAdmin()
	if exceeded := CheckActiveStudents("admin-1", true, 500); exceeded != nil {
		t.Fatalf("ADMIN should bypass the gate: %+v", exceeded)
	}
	if calls != 0 {
		t.Fatalf("provider must not be called for ADMIN, got %d", calls)
	}
}

func TestCheckActiveStudentsPaidNumericBelowFreeStillBlocks(t *testing.T) {
	limit := 2
	restore := SetPlanProviderForTests(func(string) entitlements.FitnessPlan {
		return entitlements.FitnessPlan{
			Plan:           entitlements.PlanPay,
			ActiveStudents: &limit,
		}
	})
	defer restore()

	if exceeded := CheckActiveStudents("pro-1", false, 1); exceeded != nil {
		t.Fatalf("below numeric limit should pass: %+v", exceeded)
	}
	if exceeded := CheckActiveStudents("pro-1", false, 2); exceeded == nil || exceeded.Limit != 2 {
		t.Fatalf("numeric limit should block at 2, got %+v", exceeded)
	}
}

func TestCheckWorkoutTemplatesGate(t *testing.T) {
	restore := SetPlanProviderForTests(freePlan)
	defer restore()

	if exceeded := CheckWorkoutTemplates("pro-1", false, 4); exceeded != nil {
		t.Fatalf("4 templates should be allowed: %+v", exceeded)
	}
	exceeded := CheckWorkoutTemplates("pro-1", false, 5)
	if exceeded == nil {
		t.Fatal("5 templates should reach the free limit")
	}
	if exceeded.Feature != helper.PlanFeatureWorkoutTemplates || exceeded.Limit != 5 || exceeded.Current != 5 {
		t.Fatalf("unexpected exceeded data: %+v", exceeded)
	}
	if !strings.Contains(exceeded.Message, "modelos de treino") {
		t.Fatalf("unexpected message: %q", exceeded.Message)
	}
	if over := CheckWorkoutTemplates("pro-1", true, 100); over != nil {
		t.Fatalf("ADMIN should bypass: %+v", over)
	}

	restorePaid := SetPlanProviderForTests(paidUnlimitedPlan)
	defer restorePaid()
	if over := CheckWorkoutTemplates("pro-1", false, 100); over != nil {
		t.Fatalf("paid plan should be unlimited: %+v", over)
	}
}

func TestCheckMealTemplatesGate(t *testing.T) {
	restore := SetPlanProviderForTests(freePlan)
	defer restore()

	if exceeded := CheckMealTemplates("pro-1", false, 4); exceeded != nil {
		t.Fatalf("4 templates should be allowed: %+v", exceeded)
	}
	exceeded := CheckMealTemplates("pro-1", false, 5)
	if exceeded == nil {
		t.Fatal("5 templates should reach the free limit")
	}
	if exceeded.Feature != helper.PlanFeatureMealTemplates || exceeded.Limit != 5 || exceeded.Current != 5 {
		t.Fatalf("unexpected exceeded data: %+v", exceeded)
	}
	if !strings.Contains(exceeded.Message, "modelos de refeição") {
		t.Fatalf("unexpected message: %q", exceeded.Message)
	}
	if over := CheckMealTemplates("pro-1", true, 100); over != nil {
		t.Fatalf("ADMIN should bypass: %+v", over)
	}

	restorePaid := SetPlanProviderForTests(paidUnlimitedPlan)
	defer restorePaid()
	if over := CheckMealTemplates("pro-1", false, 100); over != nil {
		t.Fatalf("paid plan should be unlimited: %+v", over)
	}
}
