package plan

import (
	"errors"
	"net/http"

	"health/helper"
	planSchema "health/schemas/plan"
	"health/service/access"

	"github.com/gin-gonic/gin"
	"gorm.io/gorm"
)

// GetPlanHandler devolve um plano de treino do aluno autorizado.
// @Summary Detalha um plano de treino
// @Tags Planos
// @Produce json
// @Param id path int true "ID do plano"
// @Param student_id query string false "Aluno (ausente = o próprio usuário)"
// @Success 200 {object} ResponsePlan
// @Failure 400 {object} helper.ErrorResponse
// @Failure 401 {object} helper.ErrorResponse
// @Failure 403 {object} helper.ErrorResponse
// @Failure 404 {object} helper.ErrorResponse
// @Router /plans/{id} [get]
func GetPlanHandler(ctx *gin.Context) {
	localizer := localizerOf(ctx)

	caller, exists := helper.GatewayCaller(ctx)
	if !exists {
		helper.SendErrorDefault(ctx, http.StatusUnauthorized, localizer)
		return
	}

	id := parseUintParam(ctx.Param("id"))
	if id == 0 {
		sendLocalizedError(ctx, http.StatusBadRequest, "invalidId")
		return
	}

	studentID, denied := access.ReadTarget(caller, helper.RequestedStudent(ctx, ""))
	if denied != nil {
		helper.SendErrorDefault(ctx, denied.Status, localizer)
		return
	}

	item, err := loadPlan(studentID, id)
	if err != nil {
		if errors.Is(err, gorm.ErrRecordNotFound) {
			helper.SendErrorDefault(ctx, http.StatusNotFound, localizer)
			return
		}
		logger.ErrF("error loading plan: %s", err.Error())
		helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizer)
		return
	}

	workouts, err := workoutMapForPlans([]planSchema.TrainingPlan{item})
	if err != nil {
		logger.ErrF("error loading plan workouts: %s", err.Error())
		helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizer)
		return
	}

	helper.SendSuccess(ctx, ConvertPlan(&item, workouts, nowUTC()))
}
