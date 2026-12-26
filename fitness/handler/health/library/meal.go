package library

import (
	"net/http"

	dietHandler "health/handler/health/diet"
	"health/helper"
	"health/schemas/link"
	libraryService "health/service/library"

	"github.com/gin-gonic/gin"
)

// ListMealTemplatesHandler lista os modelos de refeição do profissional.
// @Summary Lista modelos de refeição
// @Description Lista os modelos de refeição do profissional autenticado. Lista vazia é devolvida como [].
// @Tags Biblioteca
// @Produce json
// @Security BearerAuth
// @Success 200 {object} MealTemplateListResponse
// @Failure 401 {object} helper.ErrorResponse
// @Failure 403 {object} helper.ErrorResponse
// @Router /library/meals [get]
func ListMealTemplatesHandler(ctx *gin.Context) {
	caller, ok := requireCaller(ctx, helper.RoleNutritionist)
	if !ok {
		return
	}

	templates, err := svc.ListMealTemplates(ctx.Request.Context(), caller.ID)
	if err != nil {
		sendServiceError(ctx, err)
		return
	}
	responses := make([]MealTemplateResponse, 0, len(templates))
	for i := range templates {
		responses = append(responses, ConvertMealTemplate(&templates[i]))
	}
	helper.SendSuccess(ctx, responses)
}

// CreateMealTemplateHandler cria um modelo de refeição (gate de biblioteca no free).
// @Summary Cria modelo de refeição
// @Description Cria um modelo de refeição no acervo do profissional. No plano free, a criação está sujeita ao limite de modelos de refeição e pode retornar HTTP 402 PLAN_LIMIT_EXCEEDED.
// @Tags Biblioteca
// @Accept json
// @Produce json
// @Security BearerAuth
// @Param request body SaveMealTemplateRequest true "Modelo de refeição"
// @Success 200 {object} MealTemplateEnvelope
// @Failure 400 {object} helper.ErrorResponse
// @Failure 401 {object} helper.ErrorResponse
// @Failure 402 {object} helper.PlanLimitExceededResponse
// @Failure 403 {object} helper.ErrorResponse
// @Router /library/meals [post]
func CreateMealTemplateHandler(ctx *gin.Context) {
	caller, ok := requireCaller(ctx, helper.RoleNutritionist)
	if !ok {
		return
	}
	request := SaveMealTemplateRequest{}
	if !bindJSON(ctx, &request) {
		return
	}
	if err := request.Validate(); err != nil {
		helper.SendError(ctx, http.StatusBadRequest, err.Error())
		return
	}

	template, err := svc.CreateMealTemplate(ctx.Request.Context(), caller.ID, caller.IsAdmin(), libraryService.MealTemplateInput{
		Name:  request.Name,
		Hour:  request.Hour,
		Foods: request.FoodsInput(),
	})
	if err != nil {
		sendServiceError(ctx, err)
		return
	}
	helper.SendSuccess(ctx, ConvertMealTemplate(&template))
}

// GetMealTemplateHandler devolve um modelo de refeição do próprio profissional.
// @Summary Detalha modelo de refeição
// @Tags Biblioteca
// @Produce json
// @Security BearerAuth
// @Param id path int true "ID do modelo de refeição"
// @Success 200 {object} MealTemplateEnvelope
// @Failure 400 {object} helper.ErrorResponse
// @Failure 401 {object} helper.ErrorResponse
// @Failure 403 {object} helper.ErrorResponse
// @Failure 404 {object} helper.ErrorResponse
// @Router /library/meals/{id} [get]
func GetMealTemplateHandler(ctx *gin.Context) {
	caller, ok := requireCaller(ctx, helper.RoleNutritionist)
	if !ok {
		return
	}
	id, ok := parseIDParam(ctx)
	if !ok {
		return
	}

	template, err := svc.GetMealTemplate(ctx.Request.Context(), caller.ID, id)
	if err != nil {
		sendServiceError(ctx, err)
		return
	}
	helper.SendSuccess(ctx, ConvertMealTemplate(&template))
}

// UpdateMealTemplateHandler atualiza um modelo de refeição do profissional.
// @Summary Atualiza modelo de refeição
// @Tags Biblioteca
// @Accept json
// @Produce json
// @Security BearerAuth
// @Param id path int true "ID do modelo de refeição"
// @Param request body SaveMealTemplateRequest true "Modelo de refeição"
// @Success 200 {object} MealTemplateEnvelope
// @Failure 400 {object} helper.ErrorResponse
// @Failure 401 {object} helper.ErrorResponse
// @Failure 403 {object} helper.ErrorResponse
// @Failure 404 {object} helper.ErrorResponse
// @Router /library/meals/{id} [put]
func UpdateMealTemplateHandler(ctx *gin.Context) {
	caller, ok := requireCaller(ctx, helper.RoleNutritionist)
	if !ok {
		return
	}
	id, ok := parseIDParam(ctx)
	if !ok {
		return
	}
	request := SaveMealTemplateRequest{}
	if !bindJSON(ctx, &request) {
		return
	}
	if err := request.Validate(); err != nil {
		helper.SendError(ctx, http.StatusBadRequest, err.Error())
		return
	}

	template, err := svc.UpdateMealTemplate(ctx.Request.Context(), caller.ID, id, libraryService.MealTemplateInput{
		Name:  request.Name,
		Hour:  request.Hour,
		Foods: request.FoodsInput(),
	})
	if err != nil {
		sendServiceError(ctx, err)
		return
	}
	helper.SendSuccess(ctx, ConvertMealTemplate(&template))
}

// DeleteMealTemplateHandler exclui (soft delete) um modelo de refeição.
// @Summary Exclui modelo de refeição
// @Description Exclusão lógica (soft delete) de um modelo do próprio profissional.
// @Tags Biblioteca
// @Produce json
// @Security BearerAuth
// @Param id path int true "ID do modelo de refeição"
// @Success 200 {object} MealTemplateEnvelope
// @Failure 400 {object} helper.ErrorResponse
// @Failure 401 {object} helper.ErrorResponse
// @Failure 403 {object} helper.ErrorResponse
// @Failure 404 {object} helper.ErrorResponse
// @Router /library/meals/{id} [delete]
func DeleteMealTemplateHandler(ctx *gin.Context) {
	caller, ok := requireCaller(ctx, helper.RoleNutritionist)
	if !ok {
		return
	}
	id, ok := parseIDParam(ctx)
	if !ok {
		return
	}

	template, err := svc.DeleteMealTemplate(ctx.Request.Context(), caller.ID, id)
	if err != nil {
		sendServiceError(ctx, err)
		return
	}
	helper.SendSuccess(ctx, ConvertMealTemplate(&template))
}

// ApplyMealTemplateHandler copia o modelo para uma nova refeição do aluno.
// @Summary Aplica modelo de refeição ao aluno
// @Description Copia o modelo para criar uma nova refeição do aluno vinculado. O student_id pode vir na query ou no corpo; a query tem precedência.
// @Tags Biblioteca
// @Accept json
// @Produce json
// @Security BearerAuth
// @Param id path int true "ID do modelo de refeição"
// @Param student_id query string false "Aluno vinculado (ausente = student_id do corpo)"
// @Param request body ApplyMealTemplateRequest true "Destino"
// @Success 200 {object} diet.ResponseDiet
// @Failure 400 {object} helper.ErrorResponse
// @Failure 401 {object} helper.ErrorResponse
// @Failure 403 {object} helper.ErrorResponse
// @Failure 404 {object} helper.ErrorResponse
// @Router /library/meals/{id}/apply [post]
func ApplyMealTemplateHandler(ctx *gin.Context) {
	caller, ok := requireCaller(ctx, helper.RoleNutritionist)
	if !ok {
		return
	}
	id, ok := parseIDParam(ctx)
	if !ok {
		return
	}
	request := ApplyMealTemplateRequest{}
	if !bindOptionalJSON(ctx, &request) {
		return
	}
	studentID, ok := resolveStudentID(ctx, request.StudentID)
	if !ok {
		return
	}
	targetStudentID, ok := resolveTarget(ctx, caller, studentID, link.DomainNutritionist)
	if !ok {
		return
	}

	meal, err := svc.ApplyMealTemplate(ctx.Request.Context(), caller.ID, id, targetStudentID)
	if err != nil {
		sendServiceError(ctx, err)
		return
	}
	helper.SendSuccess(ctx, dietHandler.ConvertMealToResponse(&meal))
}
