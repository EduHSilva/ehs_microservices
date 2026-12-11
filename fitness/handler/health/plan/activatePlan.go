package plan

import (
	"errors"
	"net/http"
	"strings"

	"health/helper"
	"health/schemas/link"
	planSchema "health/schemas/plan"
	"health/service/access"

	"github.com/gin-gonic/gin"
	"gorm.io/gorm"
)

const activePlanIndex = "idx_training_plans_student_active"

// ActivatePlanHandler ativa um plano e encerra o que estava ativo.
// @Summary Ativa um plano de treino
// @Description Só existe um plano ACTIVE por aluno: o anterior passa a ENDED na mesma transação.
// @Description Ativar um plano já ativo é idempotente.
// @Tags Planos
// @Produce json
// @Param id path int true "ID do plano"
// @Param student_id query string false "Aluno (ausente = o próprio usuário)"
// @Success 200 {object} ResponsePlan
// @Failure 400 {object} helper.ErrorResponse
// @Failure 401 {object} helper.ErrorResponse
// @Failure 403 {object} helper.ErrorResponse
// @Failure 404 {object} helper.ErrorResponse
// @Failure 409 {object} helper.ErrorResponse
// @Router /plans/{id}/activate [post]
func ActivatePlanHandler(ctx *gin.Context) {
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

	if item.Status == planSchema.StatusActive {
		helper.SendSuccess(ctx, ConvertPlan(&item, workouts, nowUTC()))
		return
	}

	now := nowUTC()
	err = db.Transaction(func(tx *gorm.DB) error {
		if err := tx.Model(&planSchema.TrainingPlan{}).
			Where("student_id = ? AND status = ? AND id <> ?", studentID, planSchema.StatusActive, item.ID).
			Updates(map[string]any{
				"status":   planSchema.StatusEnded,
				"ended_at": now,
			}).Error; err != nil {
			return err
		}
		if err := tx.Model(&planSchema.TrainingPlan{}).
			Where("id = ?", item.ID).
			Updates(map[string]any{
				"status":    planSchema.StatusActive,
				"ended_at":  nil,
				"author_id": caller.ID,
			}).Error; err != nil {
			return err
		}
		return preloadPlan(tx).First(&item, item.ID).Error
	})
	if err != nil {
		if strings.Contains(err.Error(), activePlanIndex) || strings.Contains(err.Error(), "duplicate key") {
			sendLocalizedError(ctx, http.StatusConflict, "planAlreadyActive")
			return
		}
		logger.ErrF("error activating plan: %s", err.Error())
		helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizer)
		return
	}

	helper.SendSuccess(ctx, ConvertPlan(&item, workouts, nowUTC()))
}
