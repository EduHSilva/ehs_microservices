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

// CreatePlanHandler cria um plano de treino para o aluno autorizado.
// @Summary Cria um plano de treino
// @Description O plano nasce como DRAFT; use POST /plans/{id}/activate para ativá-lo.
// @Description Quando student_id é enviado, o profissional precisa ter vínculo ativo no domínio personal.
// @Tags Planos
// @Accept json
// @Produce json
// @Param request body plan.SavePlanRequest true "Plano"
// @Success 200 {object} ResponsePlan
// @Failure 400 {object} helper.ErrorResponse
// @Failure 401 {object} helper.ErrorResponse
// @Failure 403 {object} helper.ErrorResponse
// @Failure 404 {object} helper.ErrorResponse
// @Router /plans [post]
func CreatePlanHandler(ctx *gin.Context) {
	request := planSchema.SavePlanRequest{}
	localizer := localizerOf(ctx)

	caller, exists := helper.GatewayCaller(ctx)
	if !exists {
		helper.SendErrorDefault(ctx, http.StatusUnauthorized, localizer)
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

	taken, err := planNameTaken(studentID, request.Name, 0)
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

	item := planSchema.TrainingPlan{
		Name:          strings.TrimSpace(request.Name),
		StudentID:     studentID,
		AuthorID:      caller.ID,
		StartDate:     datatypes.Date(start),
		DurationWeeks: request.DurationWeeks,
		Status:        planSchema.StatusDraft,
		Phases:        buildPhases(request),
	}

	err = db.Transaction(func(tx *gorm.DB) error {
		if err := tx.Create(&item).Error; err != nil {
			return err
		}
		return preloadPlan(tx).First(&item, item.ID).Error
	})
	if err != nil {
		logger.ErrF("error creating plan: %s", err.Error())
		helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizer)
		return
	}

	helper.SendSuccess(ctx, ConvertPlan(&item, workouts, nowUTC()))
}
