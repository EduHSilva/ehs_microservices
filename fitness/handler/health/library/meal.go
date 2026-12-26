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
