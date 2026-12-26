// Package plan contains the fitness subscription gates. FREE allows up to 10
// active students and 5 workout + 5 meal templates; PAY has no limits. ADMIN
// bypasses every gate without consulting the payments service.
package plan

import (
	"fmt"
	"health/helper"
	"health/integration/entitlements"
)

// FitnessPlanProvider resolves the FITNESS plan of a user.
type FitnessPlanProvider func(userID string) entitlements.FitnessPlan

var planProvider FitnessPlanProvider = entitlements.Fitness

// SetPlanProviderForTests replaces the entitlement provider and returns a
// function that restores the previous one. Intended for unit tests only.
func SetPlanProviderForTests(provider FitnessPlanProvider) func() {
	previous := planProvider
	if provider == nil {
		provider = entitlements.Fitness
	}
	planProvider = provider
	return func() {
		planProvider = previous
	}
}

// LimitExceeded describes a blocked creation. It implements error so services
// can return it directly and handlers detect it with errors.As.
type LimitExceeded struct {
	Feature string
	Limit   int
	Current int
	Message string
}

func (e *LimitExceeded) Error() string {
	return e.Message
}

// CheckActiveStudents blocks adding a new active student when the professional
// already reached the plan limit.
func CheckActiveStudents(userID string, admin bool, current int) *LimitExceeded {
	if admin {
		return nil
	}
	plan := planProvider(userID)
	if plan.UnlimitedStudents || plan.ActiveStudents == nil {
		return nil
	}
	limit := *plan.ActiveStudents
	if current < limit {
		return nil
	}
	return &LimitExceeded{
		Feature: helper.PlanFeatureActiveStudents,
		Limit:   limit,
		Current: current,
		Message: fmt.Sprintf("Limite de alunos ativos do plano gratuito atingido (%d). Assine o plano pago para liberar alunos ilimitados.", limit),
	}
}

// CheckWorkoutTemplates blocks creating a new workout template beyond the plan
// limit.
func CheckWorkoutTemplates(userID string, admin bool, current int) *LimitExceeded {
	if admin {
		return nil
	}
	plan := planProvider(userID)
	if plan.UnlimitedLibrary || plan.WorkoutTemplates == nil {
		return nil
	}
	limit := *plan.WorkoutTemplates
	if current < limit {
		return nil
	}
	return &LimitExceeded{
		Feature: helper.PlanFeatureWorkoutTemplates,
		Limit:   limit,
		Current: current,
		Message: fmt.Sprintf("Limite de modelos de treino do plano gratuito atingido (%d). Assine o plano pago para liberar modelos ilimitados.", limit),
	}
}

// CheckMealTemplates blocks creating a new meal template beyond the plan limit.
func CheckMealTemplates(userID string, admin bool, current int) *LimitExceeded {
	if admin {
		return nil
	}
	plan := planProvider(userID)
	if plan.UnlimitedLibrary || plan.MealTemplates == nil {
		return nil
	}
	limit := *plan.MealTemplates
	if current < limit {
		return nil
	}
	return &LimitExceeded{
		Feature: helper.PlanFeatureMealTemplates,
		Limit:   limit,
		Current: current,
		Message: fmt.Sprintf("Limite de modelos de refeição do plano gratuito atingido (%d). Assine o plano pago para liberar modelos ilimitados.", limit),
	}
}
