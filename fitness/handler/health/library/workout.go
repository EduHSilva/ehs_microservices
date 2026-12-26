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
// @Summary Lista modelos de treino
// @Description Lista os modelos de treino do profissional autenticado. Lista vazia é devolvida como [].
// @Tags Biblioteca
// @Produce json
// @Security BearerAuth
// @Success 200 {object} WorkoutTemplateListResponse
// @Failure 401 {object} helper.ErrorResponse
// @Failure 403 {object} helper.ErrorResponse
// @Router /library/workouts [get]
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
// @Summary Cria modelo de treino
// @Description Cria um modelo no acervo do profissional. No plano free, a criação está sujeita ao limite de modelos de treino e pode retornar HTTP 402 PLAN_LIMIT_EXCEEDED.
// @Tags Biblioteca
// @Accept json
// @Produce json
// @Security BearerAuth
// @Param request body SaveWorkoutTemplateRequest true "Modelo de treino"
// @Success 200 {object} WorkoutTemplateEnvelope
// @Failure 400 {object} helper.ErrorResponse
// @Failure 401 {object} helper.ErrorResponse
// @Failure 402 {object} helper.PlanLimitExceededResponse
// @Failure 403 {object} helper.ErrorResponse
// @Router /library/workouts [post]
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
// @Summary Detalha modelo de treino
// @Tags Biblioteca
// @Produce json
// @Security BearerAuth
// @Param id path int true "ID do modelo de treino"
// @Success 200 {object} WorkoutTemplateEnvelope
// @Failure 400 {object} helper.ErrorResponse
// @Failure 401 {object} helper.ErrorResponse
// @Failure 403 {object} helper.ErrorResponse
// @Failure 404 {object} helper.ErrorResponse
// @Router /library/workouts/{id} [get]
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
// @Summary Atualiza modelo de treino
// @Tags Biblioteca
// @Accept json
// @Produce json
// @Security BearerAuth
// @Param id path int true "ID do modelo de treino"
// @Param request body SaveWorkoutTemplateRequest true "Modelo de treino"
// @Success 200 {object} WorkoutTemplateEnvelope
// @Failure 400 {object} helper.ErrorResponse
// @Failure 401 {object} helper.ErrorResponse
// @Failure 403 {object} helper.ErrorResponse
// @Failure 404 {object} helper.ErrorResponse
// @Router /library/workouts/{id} [put]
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
// @Summary Exclui modelo de treino
// @Description Exclusão lógica (soft delete) de um modelo do próprio profissional.
// @Tags Biblioteca
// @Produce json
// @Security BearerAuth
// @Param id path int true "ID do modelo de treino"
// @Success 200 {object} WorkoutTemplateEnvelope
// @Failure 400 {object} helper.ErrorResponse
// @Failure 401 {object} helper.ErrorResponse
// @Failure 403 {object} helper.ErrorResponse
// @Failure 404 {object} helper.ErrorResponse
// @Router /library/workouts/{id} [delete]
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
// @Summary Aplica modelo de treino ao aluno
// @Description Copia o modelo para criar um novo treino do aluno vinculado. O student_id pode vir na query ou no corpo; a query tem precedência.
// @Tags Biblioteca
// @Accept json
// @Produce json
// @Security BearerAuth
// @Param id path int true "ID do modelo de treino"
// @Param student_id query string false "Aluno vinculado (ausente = student_id do corpo)"
// @Param request body ApplyWorkoutTemplateRequest true "Destino e sobrescritas opcionais"
// @Success 200 {object} workout.ResponseWorkout
// @Failure 400 {object} helper.ErrorResponse
// @Failure 401 {object} helper.ErrorResponse
// @Failure 403 {object} helper.ErrorResponse
// @Failure 404 {object} helper.ErrorResponse
// @Router /library/workouts/{id}/apply [post]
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
// @Summary Salva treino como modelo
// @Description Salva um snapshot de um treino existente do aluno como modelo do profissional. Usa o mesmo limite de modelos do plano free e pode retornar HTTP 402 PLAN_LIMIT_EXCEEDED.
// @Tags Biblioteca
// @Accept json
// @Produce json
// @Security BearerAuth
// @Param request body SaveWorkoutFromWorkoutRequest true "Treino de origem e nome do modelo"
// @Success 200 {object} WorkoutTemplateEnvelope
// @Failure 400 {object} helper.ErrorResponse
// @Failure 401 {object} helper.ErrorResponse
// @Failure 402 {object} helper.PlanLimitExceededResponse
// @Failure 403 {object} helper.ErrorResponse
// @Failure 404 {object} helper.ErrorResponse
// @Router /library/workouts/from-workout [post]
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
