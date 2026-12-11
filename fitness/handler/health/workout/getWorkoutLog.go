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
	"gorm.io/gorm"
)

// GetWorkoutLogHandler devolve o treino registrado em um dia.
// @Summary Lê o treino do dia
// @Description Sem date devolve hoje (404 quando não há registro). Com student_id, exige vínculo ativo (leitura).
// @Tags Registro de treino
// @Produce json
// @Param date query string false "Dia (YYYY-MM-DD; ausente = hoje)"
// @Param student_id query string false "Aluno (ausente = o próprio usuário)"
// @Success 200 {object} map[string]interface{}
// @Failure 400 {object} helper.ErrorResponse
// @Failure 401 {object} helper.ErrorResponse
// @Failure 403 {object} helper.ErrorResponse
// @Failure 404 {object} helper.ErrorResponse
// @Router /workout/log [get]
func GetWorkoutLogHandler(ctx *gin.Context) {
	getI18n, _ := ctx.Get("i18n")
	localizer := getI18n.(*i18n.Localizer)

	caller, exists := helper.GatewayCaller(ctx)
	if !exists {
		helper.SendErrorDefault(ctx, http.StatusUnauthorized, localizer)
		return
	}

	studentID, denied := access.AnyDomainTarget(caller, helper.RequestedStudent(ctx, ""))
	if denied != nil {
		helper.SendErrorDefault(ctx, denied.Status, localizer)
		return
	}

	now := time.Now()
	day, err := parseLogDate(ctx.Query("date"), now)
	if err != nil {
		helper.SendError(ctx, http.StatusBadRequest, err.Error())
		return
	}

	entry := workout.WorkoutLog{}
	err = db.Where("student_id = ? AND event_date = ?", studentID, day.Format(logDateLayout)).First(&entry).Error
	if err != nil {
		if errors.Is(err, gorm.ErrRecordNotFound) {
			helper.SendErrorDefault(ctx, http.StatusNotFound, localizer)
			return
		}
		helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizer)
		return
	}

	helper.SendSuccess(ctx, ConvertWorkoutLogToResponse(&entry))
}
