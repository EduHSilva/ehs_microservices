package plan

import (
	"net/http"

	"health/helper"
	planSchema "health/schemas/plan"
	"health/service/access"

	"github.com/gin-gonic/gin"
	"github.com/nicksnyder/go-i18n/v2/i18n"
)

// GetPlansHandler lista os planos de treino do aluno autorizado.
// @Summary Lista os planos de treino
// @Description Lista vazia é devolvida como []. O plano ativo vem primeiro.
// @Tags Planos
// @Produce json
// @Param student_id query string false "Aluno (ausente = o próprio usuário)"
// @Success 200 {object} ResponsePlans
// @Failure 401 {object} helper.ErrorResponse
// @Failure 403 {object} helper.ErrorResponse
// @Failure 404 {object} helper.ErrorResponse
// @Router /plans [get]
func GetPlansHandler(ctx *gin.Context) {
	getI18n, _ := ctx.Get("i18n")
	localizer := getI18n.(*i18n.Localizer)

	caller, exists := helper.GatewayCaller(ctx)
	if !exists {
		helper.SendErrorDefault(ctx, http.StatusUnauthorized, localizer)
		return
	}

	studentID, denied := access.ReadTarget(caller, helper.RequestedStudent(ctx, ""))
	if denied != nil {
		helper.SendErrorDefault(ctx, denied.Status, localizer)
		return
	}

	items := make([]planSchema.TrainingPlan, 0)
	err := preloadPlan(db.Where("student_id = ?", studentID)).
		Order("CASE WHEN status = 'ACTIVE' THEN 0 WHEN status = 'DRAFT' THEN 1 ELSE 2 END, start_date DESC, id DESC").
		Find(&items).Error
	if err != nil {
		logger.ErrF("error loading plans: %s", err.Error())
		helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizer)
		return
	}

	workouts, err := workoutMapForPlans(items)
	if err != nil {
		logger.ErrF("error loading plan workouts: %s", err.Error())
		helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizer)
		return
	}

	helper.SendSuccess(ctx, ConvertPlans(items, workouts, nowUTC()))
}
