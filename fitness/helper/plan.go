package helper

import (
	"net/http"

	"github.com/gin-gonic/gin"
)

const PlanLimitExceededCode = "PLAN_LIMIT_EXCEEDED"

// Feature names used by the plan gates and by the 402 body.
const (
	PlanFeatureActiveStudents   = "activeStudents"
	PlanFeatureWorkoutTemplates = "workoutTemplates"
	PlanFeatureMealTemplates    = "mealTemplates"
)

// PlanLimitExceededResponse is the exact body returned by gates that block a
// creation because a free plan limit was reached.
type PlanLimitExceededResponse struct {
	Code    string `json:"code"`
	Feature string `json:"feature"`
	Limit   int    `json:"limit"`
	Current int    `json:"current"`
	Message string `json:"message"`
}

// SendPlanLimitExceeded writes HTTP 402 with the PLAN_LIMIT_EXCEEDED contract.
func SendPlanLimitExceeded(ctx *gin.Context, feature string, limit, current int, message string) {
	ctx.Header("Content-Type", "application/json; charset=utf-8")
	ctx.JSON(http.StatusPaymentRequired, PlanLimitExceededResponse{
		Code:    PlanLimitExceededCode,
		Feature: feature,
		Limit:   limit,
		Current: current,
		Message: message,
	})
}
