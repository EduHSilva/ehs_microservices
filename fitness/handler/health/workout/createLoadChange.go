package workout

import (
	"errors"
	"net/http"
	"time"

	"health/helper"
	"health/schemas/workout"
	"health/service/access"

	"github.com/gin-gonic/gin"
	"github.com/nicksnyder/go-i18n/v2/i18n"
	"gorm.io/datatypes"
	"gorm.io/gorm"
)

// CreateLoadChangeHandler registra uma mudança de carga de um exercício.
// @Summary Registra mudança de carga (somente quando muda)
// @Description Só cria linha quando a carga difere do último valor conhecido (mudança anterior ou carga do plano).
// @Description O aluno grava sempre os próprios registros; ninguém grava por outro aluno.
// @Tags Registro de treino
// @Accept json
// @Produce json
// @Param request body CreateLoadChangeRequest true "Mudança de carga"
// @Success 200 {object} map[string]interface{}
// @Failure 400 {object} helper.ErrorResponse
// @Failure 401 {object} helper.ErrorResponse
// @Failure 403 {object} helper.ErrorResponse
// @Failure 404 {object} helper.ErrorResponse
// @Router /workout/log/load [post]
func CreateLoadChangeHandler(ctx *gin.Context) {
	request := CreateLoadChangeRequest{}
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

	load := normalizeLoad(*request.Load)
	change := workout.LoadChange{}
	created := false
	err = db.Transaction(func(tx *gorm.DB) error {
		work := workout.Workout{}
		if err := tx.Where("id = ? AND student_id = ?", request.WorkoutID, studentID).First(&work).Error; err != nil {
			return err
		}

		prescribed := workout.ExerciseWorkout{}
		if err := tx.Where("workout_id = ? AND exercise_id = ?", work.ID, request.ExerciseID).First(&prescribed).Error; err != nil {
			return err
		}

		last := workout.LoadChange{}
		err := tx.
			Where("student_id = ? AND workout_id = ? AND exercise_id = ?", studentID, work.ID, request.ExerciseID).
			Order("event_date desc, id desc").
			First(&last).Error
		lastKnown := (*workout.LoadChange)(nil)
		switch {
		case err == nil:
			lastKnown = &last
			change = last
		case !errors.Is(err, gorm.ErrRecordNotFound):
			return err
		}

		if !loadChanged(lastKnownLoad(lastKnown, prescribed.Load), load) {
			// Nada foi gravado: a resposta descreve o estado do dia consultado,
			// mantendo o id da última linha quando ela existe.
			change.EventDate = datatypes.Date(day)
			change.WorkoutID = work.ID
			change.ExerciseID = request.ExerciseID
			change.Load = load
			return nil
		}

		change = workout.LoadChange{
			StudentID:  studentID,
			WorkoutID:  work.ID,
			ExerciseID: request.ExerciseID,
			Load:       load,
			EventDate:  datatypes.Date(day),
			AuthorID:   caller.ID,
		}
		if err := tx.Create(&change).Error; err != nil {
			return err
		}
		created = true
		return nil
	})
	if err != nil {
		if errors.Is(err, gorm.ErrRecordNotFound) {
			helper.SendErrorDefault(ctx, http.StatusNotFound, localizer)
			return
		}
		logger.ErrF("error registering load change: %s", err.Error())
		helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizer)
		return
	}

	helper.SendSuccess(ctx, ConvertLoadChangeToResponse(&change, created))
}
