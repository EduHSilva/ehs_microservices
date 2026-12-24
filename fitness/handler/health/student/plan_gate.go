package student

import (
	"health/helper"
	"health/integration/users"
	"health/service/links"
	"health/service/plan"
)

// The link/plan dependencies are package variables so tests can stub them.
var (
	countActiveStudents          = links.CountActiveStudents
	professionalHasActiveStudent = links.ProfessionalHasActiveStudent
	isProfessionalAdmin          = defaultIsProfessionalAdmin
)

// invitePlanLimit enforces the professional's active-student limit when a new
// invitation is created. PENDING invitations do not count as active students.
func invitePlanLimit(caller helper.Caller) (*plan.LimitExceeded, error) {
	if caller.IsAdmin() {
		return nil, nil
	}
	current, err := countActiveStudents(caller.ID)
	if err != nil {
		return nil, err
	}
	return plan.CheckActiveStudents(caller.ID, false, current), nil
}

// acceptPlanLimit revalidates the professional's limit on acceptance. When the
// student already counts as active for this professional (link in the other
// domain), accepting does not add a new student and is not blocked.
func acceptPlanLimit(professionalID, studentID string) (*plan.LimitExceeded, error) {
	if isProfessionalAdmin(professionalID) {
		return nil, nil
	}
	if professionalHasActiveStudent(professionalID, studentID) {
		return nil, nil
	}
	current, err := countActiveStudents(professionalID)
	if err != nil {
		return nil, err
	}
	return plan.CheckActiveStudents(professionalID, false, current), nil
}

// defaultIsProfessionalAdmin checks, best-effort, whether the inviting
// professional is an ADMIN account (which bypasses plan limits).
func defaultIsProfessionalAdmin(professionalID string) bool {
	if !users.Enabled() {
		return false
	}
	profile, found, err := users.Get(professionalID)
	if err != nil || !found {
		return false
	}
	return profile.HasRole(helper.RoleAdmin)
}
