package workout

import (
	"net/http"
	"strconv"
	"strings"

	"health/helper"
	"health/schemas/workout"
	"health/service/access"

	"github.com/gin-gonic/gin"
	"github.com/nicksnyder/go-i18n/v2/i18n"
)

// GetLoadChangesHandler lista as mudanças de carga do intervalo.
// @Summary Lista as mudanças de carga
// @Description Intervalo inclusivo (YYYY-MM-DD, máximo 366 dias), ordenado por data; lista vazia volta como [].
// @Description Com student_id, exige vínculo ativo (leitura).
// @Tags Registro de treino
// @Produce json
// @Param from query string true "Início do intervalo (YYYY-MM-DD)"
// @Param to query string true "Fim do intervalo (YYYY-MM-DD)"
// @Param workout_id query string false "Filtra por treino"
// @Param student_id query string false "Aluno (ausente = o próprio usuário)"
// @Success 200 {object} map[string]interface{}
// @Failure 400 {object} helper.ErrorResponse
// @Failure 401 {object} helper.ErrorResponse
// @Failure 403 {object} helper.ErrorResponse
// @Failure 404 {object} helper.ErrorResponse
// @Router /workout/log/loads [get]
func GetLoadChangesHandler(ctx *gin.Context) {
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

	query := db.
		Where("student_id = ? AND event_date >= ? AND event_date <= ?", studentID, from.Format(logDateLayout), to.Format(logDateLayout))
	if raw := strings.TrimSpace(ctx.Query("workout_id")); raw != "" {
		workoutID, err := strconv.ParseUint(raw, 10, 64)
		if err != nil || workoutID == 0 {
			helper.SendError(ctx, http.StatusBadRequest, "workout_id inválido")
			return
		}
		query = query.Where("workout_id = ?", workoutID)
	}

	changes := make([]workout.LoadChange, 0)
	if err := query.Order("event_date asc, id asc").Find(&changes).Error; err != nil {
		helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizer)
		return
	}

	responses := make([]LoadChangeResponse, 0, len(changes))
	for i := range changes {
		responses = append(responses, ConvertLoadChangeToResponse(&changes[i], true))
	}
	helper.SendSuccess(ctx, responses)
}
