package plan

import (
	"errors"
	"net/http"

	"health/helper"
	"health/schemas/link"
	planSchema "health/schemas/plan"
	"health/service/access"

	"github.com/gin-gonic/gin"
	"gorm.io/gorm"
)

// DeletePlanHandler exclui um plano de treino do aluno autorizado.
// @Summary Exclui um plano de treino
// @Description As fases e associações de treino do plano são removidas junto.
// @Tags Planos
// @Produce json
// @Param id path int true "ID do plano"
// @Param student_id query string false "Aluno (ausente = o próprio usuário)"
// @Success 200 {object} ResponsePlan
// @Failure 400 {object} helper.ErrorResponse
// @Failure 401 {object} helper.ErrorResponse
// @Failure 403 {object} helper.ErrorResponse
// @Failure 404 {object} helper.ErrorResponse
// @Router /plans/{id} [delete]
func DeletePlanHandler(ctx *gin.Context) {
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

	studentID, denied := access.WriteTarget(caller, helper.RequestedStudent(ctx, ""), link.DomainPersonal)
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
	response := ConvertPlan(&item, workouts, nowUTC())

	err = db.Transaction(func(tx *gorm.DB) error {
		phaseIDs := make([]uint, 0)
		if err := tx.Model(&planSchema.TrainingPlanPhase{}).
			Where("plan_id = ?", item.ID).
			Pluck("id", &phaseIDs).Error; err != nil {
			return err
		}
		if len(phaseIDs) > 0 {
			if err := tx.Unscoped().Where("phase_id IN ?", phaseIDs).
				Delete(&planSchema.TrainingPlanPhaseWorkout{}).Error; err != nil {
				return err
			}
			if err := tx.Unscoped().Where("id IN ?", phaseIDs).
				Delete(&planSchema.TrainingPlanPhase{}).Error; err != nil {
				return err
			}
		}
		return tx.Delete(&planSchema.TrainingPlan{}, item.ID).Error
	})
	if err != nil {
		logger.ErrF("error deleting plan: %s", err.Error())
		helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizer)
		return
	}

	helper.SendSuccess(ctx, response)
}
