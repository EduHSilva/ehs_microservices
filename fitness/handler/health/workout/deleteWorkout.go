package workout

import (
	"errors"
	"net/http"

	"health/helper"
	"health/schemas/link"
	planSchema "health/schemas/plan"
	"health/schemas/workout"
	"health/service/access"

	"github.com/gin-gonic/gin"
	"github.com/nicksnyder/go-i18n/v2/i18n"
	"gorm.io/gorm"
)

// DeleteWorkoutHandler exclui um treino do aluno autorizado.
// @Summary Exclui um treino
// @Tags Treinos
// @Produce json
// @Param id query int true "ID do treino"
// @Param student_id query string false "Aluno (ausente = o próprio usuário)"
// @Success 200 {object} ResponseWorkout
// @Failure 401 {object} helper.ErrorResponse
// @Failure 403 {object} helper.ErrorResponse
// @Failure 404 {object} helper.ErrorResponse
// @Router /workout [delete]
func DeleteWorkoutHandler(ctx *gin.Context) {
	id := ctx.Query("id")

	getI18n, _ := ctx.Get("i18n")
	locale, _ := ctx.Get("locale")
	localizer := getI18n.(*i18n.Localizer)

	if id == "" {
		helper.SendError(ctx, http.StatusBadRequest,
			helper.ErrParamIsRequired("id", "query param").Error())
		return
	}

	caller, exists := helper.GatewayCaller(ctx)
	if !exists {
		helper.SendErrorDefault(ctx, http.StatusUnauthorized, localizer)
		return
	}

	studentID, denied := access.WriteTarget(caller, helper.RequestedStudent(ctx, ""), link.DomainPersonal)
	if denied != nil {
		helper.SendErrorDefault(ctx, denied.Status, localizer)
		return
	}

	work := &workout.Workout{}
	err := preloadWorkoutExercises(db.Where("id = ? AND student_id = ?", id, studentID)).
		First(work).Error
	if err != nil {
		if errors.Is(err, gorm.ErrRecordNotFound) {
			helper.SendErrorDefault(ctx, http.StatusNotFound, localizer)
			return
		}
		helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizer)
		return
	}

	// Plan phases may link this workout; drop the links so the plan timeline
	// never points to a deleted workout.
	err = db.Transaction(func(tx *gorm.DB) error {
		if err := tx.Unscoped().Where("workout_id = ?", work.ID).
			Delete(&planSchema.TrainingPlanPhaseWorkout{}).Error; err != nil {
			return err
		}
		return tx.Delete(work).Error
	})
	if err != nil {
		helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizer)
		return
	}

	helper.SendSuccess(ctx, ConvertWorkoutToWorkoutResponse(work, locale))
}
