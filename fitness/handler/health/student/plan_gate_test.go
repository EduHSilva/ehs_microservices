package student

import (
	"errors"
	"testing"

	"health/helper"
	"health/integration/entitlements"
	"health/service/plan"
)

func stubStudentPlanDeps(t *testing.T, countFn func(string) (int, error), hasActiveFn func(string, string) bool, adminFn func(string) bool) {
	t.Helper()
	originalCount := countActiveStudents
	originalHasActive := professionalHasActiveStudent
	originalAdmin := isProfessionalAdmin
	countActiveStudents = countFn
	professionalHasActiveStudent = hasActiveFn
	isProfessionalAdmin = adminFn
	t.Cleanup(func() {
		countActiveStudents = originalCount
		professionalHasActiveStudent = originalHasActive
		isProfessionalAdmin = originalAdmin
	})
}

func stubPlan(t *testing.T, provider plan.FitnessPlanProvider) {
	t.Helper()
	restore := plan.SetPlanProviderForTests(provider)
	t.Cleanup(restore)
}

func TestInvitePlanLimitFree(t *testing.T) {
	cases := []struct {
		current    int
		exceeded   bool
		wantStatus int
	}{
		{current: 0},
		{current: 9},
		{current: 10, exceeded: true},
		{current: 11, exceeded: true},
	}
	for _, tc := range cases {
		stubPlan(t, func(string) entitlements.FitnessPlan { return entitlements.FreeFitnessPlan() })
		gotProfessional := ""
		stubStudentPlanDeps(t, func(professionalID string) (int, error) {
			gotProfessional = professionalID
			return tc.current, nil
		}, nil, func(string) bool { return false })

		caller := helper.Caller{ID: "pro-1", Roles: map[string]bool{helper.RolePersonal: true}}
		exceeded, err := invitePlanLimit(caller)
		if err != nil {
			t.Fatalf("current %d: unexpected error %v", tc.current, err)
		}
		if gotProfessional != "pro-1" {
			t.Fatalf("count must use the caller's id, got %q", gotProfessional)
		}
		if tc.exceeded {
			if exceeded == nil {
				t.Fatalf("current %d: expected limit exceeded", tc.current)
			}
			if exceeded.Feature != helper.PlanFeatureActiveStudents || exceeded.Limit != 10 || exceeded.Current != tc.current {
				t.Fatalf("current %d: unexpected exceeded %+v", tc.current, exceeded)
			}
		} else if exceeded != nil {
			t.Fatalf("current %d: should be allowed, got %+v", tc.current, exceeded)
		}
	}
}

func TestInvitePlanLimitPaidAndAdmin(t *testing.T) {
	stubPlan(t, func(string) entitlements.FitnessPlan {
		return entitlements.FitnessPlan{Plan: entitlements.PlanPay, UnlimitedStudents: true, UnlimitedLibrary: true}
	})
	stubStudentPlanDeps(t, func(string) (int, error) { return 500, nil }, nil, func(string) bool { return false })
	caller := helper.Caller{ID: "pro-1", Roles: map[string]bool{helper.RolePersonal: true}}
	if exceeded, err := invitePlanLimit(caller); err != nil || exceeded != nil {
		t.Fatalf("paid plan should be unlimited, got exceeded=%+v err=%v", exceeded, err)
	}

	// ADMIN bypasses without counting or consulting the plan provider.
	stubPlan(t, func(string) entitlements.FitnessPlan {
		t.Fatal("plan provider must not be called for ADMIN")
		return entitlements.FreeFitnessPlan()
	})
	stubStudentPlanDeps(t, func(string) (int, error) {
		t.Fatal("active students must not be counted for ADMIN")
		return 0, nil
	}, nil, func(string) bool { return false })
	admin := helper.Caller{ID: "admin-1", Roles: map[string]bool{helper.RoleAdmin: true}}
	if exceeded, err := invitePlanLimit(admin); err != nil || exceeded != nil {
		t.Fatalf("ADMIN should bypass, got exceeded=%+v err=%v", exceeded, err)
	}
}

func TestInvitePlanLimitCountError(t *testing.T) {
	stubPlan(t, func(string) entitlements.FitnessPlan { return entitlements.FreeFitnessPlan() })
	boom := errors.New("db down")
	stubStudentPlanDeps(t, func(string) (int, error) { return 0, boom }, nil, func(string) bool { return false })
	caller := helper.Caller{ID: "pro-1", Roles: map[string]bool{helper.RolePersonal: true}}
	exceeded, err := invitePlanLimit(caller)
	if !errors.Is(err, boom) || exceeded != nil {
		t.Fatalf("expected count error to propagate, got exceeded=%+v err=%v", exceeded, err)
	}
}

func TestAcceptPlanLimitFree(t *testing.T) {
	stubPlan(t, func(string) entitlements.FitnessPlan { return entitlements.FreeFitnessPlan() })
	counted := ""
	stubStudentPlanDeps(t, func(professionalID string) (int, error) {
		counted = professionalID
		return 10, nil
	}, func(professionalID, studentID string) bool {
		if professionalID != "pro-1" || studentID != "student-9" {
			t.Fatalf("unexpected active check args: %q %q", professionalID, studentID)
		}
		return false
	}, func(string) bool { return false })

	exceeded, err := acceptPlanLimit("pro-1", "student-9")
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if counted != "pro-1" {
		t.Fatalf("count must use the professional id, got %q", counted)
	}
	if exceeded == nil || exceeded.Feature != helper.PlanFeatureActiveStudents || exceeded.Limit != 10 || exceeded.Current != 10 {
		t.Fatalf("expected free limit exceeded, got %+v", exceeded)
	}

	// Below the limit the acceptance passes.
	stubStudentPlanDeps(t, func(string) (int, error) { return 9, nil }, func(string, string) bool { return false }, func(string) bool { return false })
	if exceeded, err := acceptPlanLimit("pro-1", "student-9"); err != nil || exceeded != nil {
		t.Fatalf("9 active should allow acceptance, got exceeded=%+v err=%v", exceeded, err)
	}
}

func TestAcceptPlanLimitAlreadyActiveStudentInOtherDomain(t *testing.T) {
	stubPlan(t, func(string) entitlements.FitnessPlan {
		t.Fatal("plan provider must not be called when the student is already active")
		return entitlements.FreeFitnessPlan()
	})
	stubStudentPlanDeps(t, func(string) (int, error) {
		t.Fatal("active students must not be counted when the student is already active")
		return 0, nil
	}, func(professionalID, studentID string) bool {
		return professionalID == "pro-1" && studentID == "student-1"
	}, func(string) bool { return false })

	if exceeded, err := acceptPlanLimit("pro-1", "student-1"); err != nil || exceeded != nil {
		t.Fatalf("already active student should not be blocked, got exceeded=%+v err=%v", exceeded, err)
	}
}

func TestAcceptPlanLimitPaidAndAdmin(t *testing.T) {
	stubPlan(t, func(string) entitlements.FitnessPlan {
		return entitlements.FitnessPlan{Plan: entitlements.PlanPay, UnlimitedStudents: true, UnlimitedLibrary: true}
	})
	stubStudentPlanDeps(t, func(string) (int, error) { return 500, nil }, func(string, string) bool { return false }, func(string) bool { return false })
	if exceeded, err := acceptPlanLimit("pro-1", "student-1"); err != nil || exceeded != nil {
		t.Fatalf("paid professional should not be blocked, got exceeded=%+v err=%v", exceeded, err)
	}

	// When the professional is an ADMIN account, acceptance bypasses counts and
	// the plan provider entirely.
	stubPlan(t, func(string) entitlements.FitnessPlan {
		t.Fatal("plan provider must not be called for an ADMIN professional")
		return entitlements.FreeFitnessPlan()
	})
	stubStudentPlanDeps(t, func(string) (int, error) {
		t.Fatal("active students must not be counted for an ADMIN professional")
		return 0, nil
	}, func(string, string) bool { return false }, func(professionalID string) bool {
		return professionalID == "admin-pro"
	})
	if exceeded, err := acceptPlanLimit("admin-pro", "student-1"); err != nil || exceeded != nil {
		t.Fatalf("ADMIN professional should bypass, got exceeded=%+v err=%v", exceeded, err)
	}
}

func TestAcceptPlanLimitCountError(t *testing.T) {
	stubPlan(t, func(string) entitlements.FitnessPlan { return entitlements.FreeFitnessPlan() })
	boom := errors.New("db down")
	stubStudentPlanDeps(t, func(string) (int, error) { return 0, boom }, func(string, string) bool { return false }, func(string) bool { return false })
	exceeded, err := acceptPlanLimit("pro-1", "student-1")
	if !errors.Is(err, boom) || exceeded != nil {
		t.Fatalf("expected count error to propagate, got exceeded=%+v err=%v", exceeded, err)
	}
}
