package library

import (
	"context"
	"encoding/json"
	"errors"
	"io"
	"net/http"
	"strconv"
	"strings"

	"health/config"
	"health/helper"
	dietSchema "health/schemas/diet"
	librarySchema "health/schemas/library"
	"health/schemas/link"
	workoutSchema "health/schemas/workout"
	accessService "health/service/access"
	libraryService "health/service/library"
	"health/service/plan"

	"github.com/gin-gonic/gin"
	"github.com/nicksnyder/go-i18n/v2/i18n"
	"golang.org/x/text/language"
)

// Service is the library contract used by the handlers.
type Service interface {
	ListWorkoutTemplates(ctx context.Context, authorID string) ([]librarySchema.WorkoutTemplate, error)
	GetWorkoutTemplate(ctx context.Context, authorID string, id uint) (librarySchema.WorkoutTemplate, error)
	CreateWorkoutTemplate(ctx context.Context, authorID string, admin bool, input libraryService.WorkoutTemplateInput) (librarySchema.WorkoutTemplate, error)
	UpdateWorkoutTemplate(ctx context.Context, authorID string, id uint, input libraryService.WorkoutTemplateInput) (librarySchema.WorkoutTemplate, error)
	DeleteWorkoutTemplate(ctx context.Context, authorID string, id uint) (librarySchema.WorkoutTemplate, error)
	ApplyWorkoutTemplate(ctx context.Context, authorID string, templateID uint, studentID, nameOverride string, dayOverride *uint) (workoutSchema.Workout, error)
	SaveWorkoutAsTemplate(ctx context.Context, authorID string, admin bool, studentID string, workoutID uint, nameOverride string) (librarySchema.WorkoutTemplate, error)

	ListMealTemplates(ctx context.Context, authorID string) ([]librarySchema.MealTemplate, error)
	GetMealTemplate(ctx context.Context, authorID string, id uint) (librarySchema.MealTemplate, error)
	CreateMealTemplate(ctx context.Context, authorID string, admin bool, input libraryService.MealTemplateInput) (librarySchema.MealTemplate, error)
	UpdateMealTemplate(ctx context.Context, authorID string, id uint, input libraryService.MealTemplateInput) (librarySchema.MealTemplate, error)
	DeleteMealTemplate(ctx context.Context, authorID string, id uint) (librarySchema.MealTemplate, error)
	ApplyMealTemplate(ctx context.Context, authorID string, templateID uint, studentID string) (dietSchema.Meal, error)
}

var (
	logger *config.Logger
	svc    Service

	// writeTarget is injectable so handler tests can exercise role/link errors
	// without a database/users service.
	writeTarget = accessService.WriteTarget
)

func InitHandler() {
	logger = config.GetLogger("handler library")
	svc = libraryService.NewService(libraryService.NewStore(config.GetDB()))
}

func SetService(service Service) {
	svc = service
}

func localizerOf(ctx *gin.Context) *i18n.Localizer {
	getI18n, _ := ctx.Get("i18n")
	if localizer, ok := getI18n.(*i18n.Localizer); ok && localizer != nil {
		return localizer
	}
	bundle := config.GetBundler()
	if bundle == nil {
		bundle = i18n.NewBundle(language.English)
		bundle.RegisterUnmarshalFunc("json", json.Unmarshal)
		_, _ = bundle.LoadMessageFileFS(config.Files, "i18n/en.json")
		_, _ = bundle.LoadMessageFileFS(config.Files, "i18n/pt.json")
	}
	return i18n.NewLocalizer(bundle, "pt-BR")
}

func requireCaller(ctx *gin.Context, role string) (helper.Caller, bool) {
	caller, exists := helper.GatewayCaller(ctx)
	if !exists {
		helper.SendErrorDefault(ctx, http.StatusUnauthorized, localizerOf(ctx))
		return helper.Caller{}, false
	}
	if !caller.HasRole(role) {
		helper.SendErrorDefault(ctx, http.StatusForbidden, localizerOf(ctx))
		return helper.Caller{}, false
	}
	return caller, true
}

func parseIDParam(ctx *gin.Context) (uint, bool) {
	raw := strings.TrimSpace(ctx.Param("id"))
	parsed, err := strconv.ParseUint(raw, 10, 64)
	if err != nil || parsed == 0 {
		message := localizerOf(ctx).MustLocalize(&i18n.LocalizeConfig{MessageID: "invalidId"})
		helper.SendError(ctx, http.StatusBadRequest, message)
		return 0, false
	}
	return uint(parsed), true
}

func bindJSON(ctx *gin.Context, target any) bool {
	if err := ctx.BindJSON(target); err != nil {
		helper.SendError(ctx, http.StatusBadRequest, err.Error())
		return false
	}
	return true
}

func bindOptionalJSON(ctx *gin.Context, target any) bool {
	if err := ctx.ShouldBindJSON(target); err != nil && !errors.Is(err, io.EOF) {
		helper.SendError(ctx, http.StatusBadRequest, err.Error())
		return false
	}
	return true
}

func sendServiceError(ctx *gin.Context, err error) {
	localizer := localizerOf(ctx)

	var limitExceeded *plan.LimitExceeded
	if errors.As(err, &limitExceeded) {
		helper.SendPlanLimitExceeded(ctx, limitExceeded.Feature, limitExceeded.Limit, limitExceeded.Current, limitExceeded.Message)
		return
	}

	switch {
	case errors.Is(err, libraryService.ErrNotFound):
		helper.SendErrorDefault(ctx, http.StatusNotFound, localizer)
	case errors.Is(err, libraryService.ErrAlreadyExists):
		helper.SendError(ctx, http.StatusBadRequest, localizer.MustLocalize(&i18n.LocalizeConfig{MessageID: "alreadyExists"}))
	case errors.Is(err, libraryService.ErrDayConflict):
		helper.SendError(ctx, http.StatusBadRequest, "dayOfWeek already has a workout")
	case errors.Is(err, libraryService.ErrInvalidExercise):
		helper.SendError(ctx, http.StatusBadRequest, localizer.MustLocalize(&i18n.LocalizeConfig{MessageID: "invalidExercise"}))
	case errors.Is(err, libraryService.ErrInvalidFood):
		helper.SendError(ctx, http.StatusBadRequest, localizer.MustLocalize(&i18n.LocalizeConfig{MessageID: "invalidFood"}))
	case errors.Is(err, libraryService.ErrInvalidInput):
		helper.SendError(ctx, http.StatusBadRequest, err.Error())
	default:
		if logger != nil {
			logger.ErrF("library error: %v", err)
		}
		helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizer)
	}
}

func resolveStudentID(ctx *gin.Context, bodyStudentID string) (string, bool) {
	studentID := helper.RequestedStudent(ctx, bodyStudentID)
	if studentID == "" {
		helper.SendError(ctx, http.StatusBadRequest, helper.ErrParamIsRequired("student_id", "string").Error())
		return "", false
	}
	return studentID, true
}

func resolveTarget(ctx *gin.Context, caller helper.Caller, requested string, domain link.Domain) (string, bool) {
	studentID, denied := writeTarget(caller, requested, domain)
	if denied != nil {
		helper.SendErrorDefault(ctx, denied.Status, localizerOf(ctx))
		return "", false
	}
	return studentID, true
}
