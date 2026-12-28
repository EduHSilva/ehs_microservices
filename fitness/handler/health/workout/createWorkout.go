package workout

import (
	"errors"
	"net/http"

	"health/helper"
	"health/schemas/link"
	"health/schemas/workout"
	"health/service/access"

	"github.com/gin-gonic/gin"
	"github.com/nicksnyder/go-i18n/v2/i18n"
	"gorm.io/gorm"
)

// CreateWorkoutHandler cria um treino para o aluno autorizado.
// @Summary Cria um treino
// @Description Quando student_id é enviado, o profissional precisa ter vínculo ativo no domínio personal.
// @Tags Treinos
// @Accept json
// @Produce json
// @Param request body CreateWorkoutRequest true "Treino"
// @Success 200 {object} ResponseWorkout
// @Failure 400 {object} helper.ErrorResponse
// @Failure 401 {object} helper.ErrorResponse
// @Failure 403 {object} helper.ErrorResponse
// @Failure 404 {object} helper.ErrorResponse
// @Router /workout [post]
func CreateWorkoutHandler(ctx *gin.Context) {
	request := CreateWorkoutRequest{}
	getI18n, _ := ctx.Get("i18n")
	locale, _ := ctx.Get("locale")
	localizer := getI18n.(*i18n.Localizer)

	caller, exists := helper.GatewayCaller(ctx)
	if !exists {
		helper.SendErrorDefault(ctx, http.StatusUnauthorized, localizer)
		return
	}

	if err := ctx.BindJSON(&request); err != nil {
		logger.ErrF("validation error: %v", err.Error())
		helper.SendError(ctx, http.StatusBadRequest, err.Error())
		return
	}

	if err := request.Validate(); err != nil {
		logger.ErrF("validation error: %v", err.Error())
		helper.SendError(ctx, http.StatusBadRequest, err.Error())
		return
	}

	studentID, denied := access.WriteTarget(caller, helper.RequestedStudent(ctx, request.StudentID), link.DomainPersonal)
	if denied != nil {
		helper.SendErrorDefault(ctx, denied.Status, localizer)
		return
	}

	if valid, err := validateWorkoutExerciseIDs(caller.ID, request.Exercises); err != nil {
		logger.ErrF("error validating workout exercises: %s", err.Error())
		helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizer)
		return
	} else if !valid {
		helper.SendErrorDefault(ctx, http.StatusNotFound, localizer)
		return
	}

	if request.DayOfWeek != nil && *request.DayOfWeek > 0 {
		var taken int64
		if err := db.Model(&workout.Workout{}).
			Where("student_id = ? AND day_of_week = ?", studentID, *request.DayOfWeek).
			Count(&taken).Error; err != nil {
			logger.ErrF("Error checking workout day: %s", err.Error())
			helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizer)
			return
		}
		if taken > 0 {
			helper.SendError(ctx, http.StatusBadRequest, "dayOfWeek already has a workout")
			return
		}
	}

	var existingWorkout workout.Workout
	if err := db.Where("name = ? AND student_id = ?", request.Name, studentID).First(&existingWorkout).Error; err == nil {
		logger.Err("Workout already exists")
		message := localizer.MustLocalize(&i18n.LocalizeConfig{
			MessageID: "alreadyExists",
		})
		helper.SendError(ctx, http.StatusBadRequest, message)
		return
	} else if !errors.Is(err, gorm.ErrRecordNotFound) {
		logger.ErrF("Error checking workout existence: %s", err.Error())
		helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizer)
		return
	}

	dayOfWeek := uint(0)
	if request.DayOfWeek != nil {
		dayOfWeek = *request.DayOfWeek
	}
	work := workout.Workout{
		Name:      request.Name,
		StudentID: studentID,
		AuthorID:  caller.ID,
		DayOfWeek: dayOfWeek,
	}

	for i, e := range request.Exercises {
		work.Exercises = append(work.Exercises, buildExerciseWorkout(e, 0, i+1))
	}

	err := db.Transaction(func(tx *gorm.DB) error {
		if err := tx.Create(&work).Error; err != nil {
			return err
		}
		return preloadWorkoutExercises(tx).First(&work, work.ID).Error
	})
	if err != nil {
		logger.ErrF("Error in CreateWorkoutHandler: %s", err.Error())
		helper.SendError(ctx, http.StatusInternalServerError, err.Error())
		return
	}

	helper.SendSuccess(ctx, ConvertWorkoutToWorkoutResponse(&work, locale))
}

func validateWorkoutExerciseIDs(callerID string, exercises []ExerciseWorkoutRequest) (bool, error) {
	ids := make([]uint, 0, len(exercises))
	seen := make(map[uint]struct{}, len(exercises))
	for _, exercise := range exercises {
		if _, ok := seen[exercise.ExerciseID]; ok {
			continue
		}
		seen[exercise.ExerciseID] = struct{}{}
		ids = append(ids, exercise.ExerciseID)
	}

	var count int64
	err := db.Model(&workout.Exercise{}).
		Where("id IN ?", ids).
		Where("author_id IS NULL OR author_id = '' OR author_id = ?", callerID).
		Count(&count).Error
	if err != nil {
		return false, err
	}
	return int(count) == len(ids), nil
}
