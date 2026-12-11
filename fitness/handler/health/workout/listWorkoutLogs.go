package workout

import (
	"net/http"

	"health/helper"
	"health/schemas/workout"
	"health/service/access"

	"github.com/gin-gonic/gin"
	"github.com/nicksnyder/go-i18n/v2/i18n"
)

// GetWorkoutLogsHandler lista os treinos registrados no intervalo.
// @Summary Lista os treinos do intervalo
// @Description Intervalo inclusivo (YYYY-MM-DD, máximo 366 dias), ordenado por data; lista vazia volta como [].
// @Description Com student_id, exige vínculo ativo (leitura).
// @Tags Registro de treino
// @Produce json
// @Param from query string true "Início do intervalo (YYYY-MM-DD)"
// @Param to query string true "Fim do intervalo (YYYY-MM-DD)"
// @Param student_id query string false "Aluno (ausente = o próprio usuário)"
// @Success 200 {object} map[string]interface{}
// @Failure 400 {object} helper.ErrorResponse
// @Failure 401 {object} helper.ErrorResponse
// @Failure 403 {object} helper.ErrorResponse
// @Failure 404 {object} helper.ErrorResponse
// @Router /workout/logs [get]
func GetWorkoutLogsHandler(ctx *gin.Context) {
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

	from, to, err := parseLogRange(ctx.Query("from"), ctx.Query("to"))
	if err != nil {
		helper.SendError(ctx, http.StatusBadRequest, err.Error())
		return
	}

	entries := make([]workout.WorkoutLog, 0)
	if err := db.
		Where("student_id = ? AND event_date >= ? AND event_date <= ?", studentID, from.Format(logDateLayout), to.Format(logDateLayout)).
		Order("event_date asc").
		Find(&entries).Error; err != nil {
		helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizer)
		return
	}

	responses := make([]WorkoutLogResponse, 0, len(entries))
	for i := range entries {
		responses = append(responses, ConvertWorkoutLogToResponse(&entries[i]))
	}
	helper.SendSuccess(ctx, responses)
}
