package workout

import (
	"errors"
	"net/http"
	"strings"
	"time"

	"health/helper"
	"health/schemas/workout"
	"health/service/access"

	"github.com/gin-gonic/gin"
	"github.com/nicksnyder/go-i18n/v2/i18n"
	"gorm.io/datatypes"
	"gorm.io/gorm"
)

// UpsertWorkoutLogHandler registra o treino concluído no dia.
// @Summary Registra o treino do dia (upsert)
// @Description Um registro por aluno e dia; repetir a conclusão atualiza a mesma linha.
// @Description O aluno grava sempre os próprios registros (inclusive com profissional ativo); ninguém grava por outro aluno.
// @Tags Registro de treino
// @Accept json
// @Produce json
// @Param request body UpsertWorkoutLogRequest true "Treino do dia"
// @Success 200 {object} map[string]interface{}
// @Failure 400 {object} helper.ErrorResponse
// @Failure 401 {object} helper.ErrorResponse
// @Failure 403 {object} helper.ErrorResponse
// @Failure 404 {object} helper.ErrorResponse
// @Router /workout/log [put]
func UpsertWorkoutLogHandler(ctx *gin.Context) {
	request := UpsertWorkoutLogRequest{}
	getI18n, _ := ctx.Get("i18n")
	localizer := getI18n.(*i18n.Localizer)

	if err := ctx.ShouldBindJSON(&request); err != nil {
		helper.SendError(ctx, http.StatusBadRequest, err.Error())
		return
	}
	if err := request.Validate(); err != nil {
		helper.SendError(ctx, http.StatusBadRequest, err.Error())
		return
	}

	caller, exists := helper.GatewayCaller(ctx)
	if !exists {
		helper.SendErrorDefault(ctx, http.StatusUnauthorized, localizer)
		return
	}

	studentID, denied := access.OwnTarget(caller, helper.RequestedStudent(ctx, request.StudentID))
	if denied != nil {
		helper.SendErrorDefault(ctx, denied.Status, localizer)
		return
	}

	now := time.Now()
	day, err := parseLogDate(request.Date, now)
	if err != nil {
		helper.SendError(ctx, http.StatusBadRequest, err.Error())
		return
	}
	if futureLogDate(day, now) {
		helper.SendError(ctx, http.StatusBadRequest, "date não pode ser futura")
		return
	}

	entry := workout.WorkoutLog{}
	err = db.Transaction(func(tx *gorm.DB) error {
		work := workout.Workout{}
		if err := tx.Where("id = ? AND student_id = ?", request.WorkoutID, studentID).First(&work).Error; err != nil {
			return err
		}

		err := tx.Where("student_id = ? AND event_date = ?", studentID, day.Format(logDateLayout)).First(&entry).Error
		switch {
		case errors.Is(err, gorm.ErrRecordNotFound):
			entry = workout.WorkoutLog{StudentID: studentID, EventDate: datatypes.Date(day)}
		case err != nil:
			return err
		}

		completedAt := now
		entry.WorkoutID = work.ID
		entry.WorkoutName = work.Name
		entry.CompletedAt = &completedAt
		if request.CardioMinutes != nil {
			entry.CardioMinutes = normalizeLoad(*request.CardioMinutes)
		}
		if request.Notes != nil {
			entry.Notes = strings.TrimSpace(*request.Notes)
		}
		entry.AuthorID = caller.ID
		return tx.Save(&entry).Error
	})
	if err != nil {
		if errors.Is(err, gorm.ErrRecordNotFound) {
			helper.SendErrorDefault(ctx, http.StatusNotFound, localizer)
			return
		}
		logger.ErrF("error upserting workout log: %s", err.Error())
		helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizer)
		return
	}

	helper.SendSuccess(ctx, ConvertWorkoutLogToResponse(&entry))
}
