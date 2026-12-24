package library

import (
	"net/http"

	workoutHandler "health/handler/health/workout"
	"health/helper"
	"health/schemas/link"
	libraryService "health/service/library"

	"github.com/gin-gonic/gin"
)

// ListWorkoutTemplatesHandler lista os modelos de treino do profissional.
func ListWorkoutTemplatesHandler(ctx *gin.Context) {
	caller, ok := requireCaller(ctx, helper.RolePersonal)
	if !ok {
		return
	}
	locale, _ := ctx.Get("locale")

	templates, err := svc.ListWorkoutTemplates(ctx.Request.Context(), caller.ID)
	if err != nil {
		sendServiceError(ctx, err)
		return
	}
	responses := make([]WorkoutTemplateResponse, 0, len(templates))
	for i := range templates {
		responses = append(responses, ConvertWorkoutTemplate(&templates[i], locale))
	}
	helper.SendSuccess(ctx, responses)
}

// CreateWorkoutTemplateHandler cria um modelo de treino (gate de biblioteca no free).
func CreateWorkoutTemplateHandler(ctx *gin.Context) {
	caller, ok := requireCaller(ctx, helper.RolePersonal)
	if !ok {
		return
	}
	request := SaveWorkoutTemplateRequest{}
	if !bindJSON(ctx, &request) {
		return
	}
	if err := request.Validate(); err != nil {
		helper.SendError(ctx, http.StatusBadRequest, err.Error())
		return
	}
	locale, _ := ctx.Get("locale")

	template, err := svc.CreateWorkoutTemplate(ctx.Request.Context(), caller.ID, caller.IsAdmin(), libraryService.WorkoutTemplateInput{
		Name:      request.Name,
		DayOfWeek: request.Day(),
		Exercises: request.ExercisesInput(),
	})
	if err != nil {
		sendServiceError(ctx, err)
		return
	}
	helper.SendSuccess(ctx, ConvertWorkoutTemplate(&template, locale))
}

// GetWorkoutTemplateHandler devolve um modelo de treino do próprio profissional.
func GetWorkoutTemplateHandler(ctx *gin.Context) {
	caller, ok := requireCaller(ctx, helper.RolePersonal)
	if !ok {
		return
	}
	id, ok := parseIDParam(ctx)
	if !ok {
		return
	}
	locale, _ := ctx.Get("locale")

	template, err := svc.GetWorkoutTemplate(ctx.Request.Context(), caller.ID, id)
	if err != nil {
		sendServiceError(ctx, err)
		return
	}
	helper.SendSuccess(ctx, ConvertWorkoutTemplate(&template, locale))
}

// UpdateWorkoutTemplateHandler atualiza um modelo de treino do profissional.
func UpdateWorkoutTemplateHandler(ctx *gin.Context) {
	caller, ok := requireCaller(ctx, helper.RolePersonal)
	if !ok {
		return
	}
	id, ok := parseIDParam(ctx)
	if !ok {
		return
	}
	request := SaveWorkoutTemplateRequest{}
	if !bindJSON(ctx, &request) {
		return
	}
	if err := request.Validate(); err != nil {
		helper.SendError(ctx, http.StatusBadRequest, err.Error())
		return
	}
	locale, _ := ctx.Get("locale")

	template, err := svc.UpdateWorkoutTemplate(ctx.Request.Context(), caller.ID, id, libraryService.WorkoutTemplateInput{
		Name:      request.Name,
		DayOfWeek: request.Day(),
		Exercises: request.ExercisesInput(),
	})
	if err != nil {
		sendServiceError(ctx, err)
		return
	}
	helper.SendSuccess(ctx, ConvertWorkoutTemplate(&template, locale))
}

// DeleteWorkoutTemplateHandler exclui (soft delete) um modelo de treino.
func DeleteWorkoutTemplateHandler(ctx *gin.Context) {
	caller, ok := requireCaller(ctx, helper.RolePersonal)
	if !ok {
		return
	}
	id, ok := parseIDParam(ctx)
	if !ok {
		return
	}
	locale, _ := ctx.Get("locale")

	template, err := svc.DeleteWorkoutTemplate(ctx.Request.Context(), caller.ID, id)
	if err != nil {
		sendServiceError(ctx, err)
		return
	}
	helper.SendSuccess(ctx, ConvertWorkoutTemplate(&template, locale))
}

// ApplyWorkoutTemplateHandler copia o modelo para um novo treino do aluno.
func ApplyWorkoutTemplateHandler(ctx *gin.Context) {
	caller, ok := requireCaller(ctx, helper.RolePersonal)
	if !ok {
		return
	}
	id, ok := parseIDParam(ctx)
	if !ok {
		return
	}
	request := ApplyWorkoutTemplateRequest{}
	if !bindOptionalJSON(ctx, &request) {
		return
	}
	if err := request.Validate(); err != nil {
		helper.SendError(ctx, http.StatusBadRequest, err.Error())
		return
	}
	studentID, ok := resolveStudentID(ctx, request.StudentID)
	if !ok {
		return
	}
	targetStudentID, ok := resolveTarget(ctx, caller, studentID, link.DomainPersonal)
	if !ok {
		return
	}
	locale, _ := ctx.Get("locale")

	work, err := svc.ApplyWorkoutTemplate(ctx.Request.Context(), caller.ID, id, targetStudentID, request.Name, request.DayOverride())
	if err != nil {
		sendServiceError(ctx, err)
		return
	}
	helper.SendSuccess(ctx, workoutHandler.ConvertWorkoutToWorkoutResponse(&work, locale))
}

// SaveWorkoutTemplateFromWorkoutHandler salva um treino existente do aluno como
// modelo do profissional (snapshot). Usa o mesmo gate da criação manual.
func SaveWorkoutTemplateFromWorkoutHandler(ctx *gin.Context) {
	caller, ok := requireCaller(ctx, helper.RolePersonal)
	if !ok {
		return
	}
	request := SaveWorkoutFromWorkoutRequest{}
	if !bindJSON(ctx, &request) {
		return
	}
	if err := request.Validate(); err != nil {
		helper.SendError(ctx, http.StatusBadRequest, err.Error())
		return
	}
	studentID, ok := resolveStudentID(ctx, request.StudentID)
	if !ok {
		return
	}
	targetStudentID, ok := resolveTarget(ctx, caller, studentID, link.DomainPersonal)
	if !ok {
		return
	}
	locale, _ := ctx.Get("locale")

	template, err := svc.SaveWorkoutAsTemplate(ctx.Request.Context(), caller.ID, caller.IsAdmin(), targetStudentID, request.WorkoutID, request.Name)
	if err != nil {
		sendServiceError(ctx, err)
		return
	}
	helper.SendSuccess(ctx, ConvertWorkoutTemplate(&template, locale))
}
