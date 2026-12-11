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
	"gorm.io/datatypes"
	"gorm.io/gorm"
)

// UpdatePlanHandler substitui nome, início, duração e fases de um plano.
// @Summary Atualiza um plano de treino
// @Description As fases são encadeadas e substituídas em bloco, como os exercícios de um treino.
// @Tags Planos
// @Accept json
// @Produce json
// @Param id path int true "ID do plano"
// @Param request body plan.SavePlanRequest true "Plano"
// @Success 200 {object} ResponsePlan
// @Failure 400 {object} helper.ErrorResponse
// @Failure 401 {object} helper.ErrorResponse
// @Failure 403 {object} helper.ErrorResponse
// @Failure 404 {object} helper.ErrorResponse
// @Router /plans/{id} [put]
func UpdatePlanHandler(ctx *gin.Context) {
	request := planSchema.SavePlanRequest{}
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

	if err := ctx.BindJSON(&request); err != nil {
		logger.ErrF("validation error: %s", err.Error())
		helper.SendError(ctx, http.StatusBadRequest, err.Error())
		return
	}
	if err := request.Validate(); err != nil {
		logger.ErrF("validation error: %s", err.Error())
		helper.SendError(ctx, http.StatusBadRequest, err.Error())
		return
	}

	studentID, denied := access.WriteTarget(caller, helper.RequestedStudent(ctx, request.StudentID), link.DomainPersonal)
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

	workouts, err := ownedWorkoutMap(studentID, collectWorkoutIDs(request))
	if err != nil {
		if errors.Is(err, errWorkoutNotOwned) {
			helper.SendError(ctx, http.StatusBadRequest, err.Error())
			return
		}
		logger.ErrF("error checking plan workouts: %s", err.Error())
		helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizer)
		return
	}

	taken, err := planNameTaken(studentID, request.Name, item.ID)
	if err != nil {
		logger.ErrF("error checking plan name: %s", err.Error())
		helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizer)
		return
	}
	if taken {
		sendLocalizedError(ctx, http.StatusBadRequest, "alreadyExists")
		return
	}

	start, err := planSchema.ParseDate(request.StartDate)
	if err != nil {
		helper.SendError(ctx, http.StatusBadRequest, err.Error())
		return
	}

	err = db.Transaction(func(tx *gorm.DB) error {
		if err := tx.Model(&planSchema.TrainingPlan{}).
			Where("id = ?", item.ID).
			Updates(map[string]any{
				"name":           strings.TrimSpace(request.Name),
				"author_id":      caller.ID,
				"start_date":     datatypes.Date(start),
				"duration_weeks": request.DurationWeeks,
			}).Error; err != nil {
			return err
		}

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

		phases := buildPhases(request)
		for i := range phases {
			phases[i].PlanID = item.ID
		}
		if err := tx.Create(&phases).Error; err != nil {
			return err
		}

		return preloadPlan(tx).First(&item, item.ID).Error
	})
	if err != nil {
		logger.ErrF("error updating plan: %s", err.Error())
		helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizer)
		return
	}

	helper.SendSuccess(ctx, ConvertPlan(&item, workouts, nowUTC()))
}
