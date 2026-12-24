package library

import (
	"context"
	"encoding/json"
	"errors"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"

	dietHandler "health/handler/health/diet"
	workoutHandler "health/handler/health/workout"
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

func testLocalizer() *i18n.Localizer {
	bundle := i18n.NewBundle(language.English)
	bundle.AddMessages(language.English,
		&i18n.Message{ID: "invalidId", Other: "invalid id"},
		&i18n.Message{ID: "notFound", Other: "not found"},
		&i18n.Message{ID: "unauthorized", Other: "unauthorized"},
		&i18n.Message{ID: "forbidden", Other: "forbidden"},
		&i18n.Message{ID: "genericError500", Other: "generic error"},
		&i18n.Message{ID: "unavailable", Other: "unavailable"},
		&i18n.Message{ID: "alreadyExists", Other: "already exists"},
		&i18n.Message{ID: "invalidExercise", Other: "invalid exercise"},
		&i18n.Message{ID: "invalidFood", Other: "invalid food"},
	)
	return i18n.NewLocalizer(bundle, "en")
}

// fakeService implements Service through optional function fields. Calling an
// unset method fails the test, proving the handler did not reach the service.
type fakeService struct {
	t *testing.T

	listWorkoutTemplatesFn  func(ctx context.Context, authorID string) ([]librarySchema.WorkoutTemplate, error)
	getWorkoutTemplateFn    func(ctx context.Context, authorID string, id uint) (librarySchema.WorkoutTemplate, error)
	createWorkoutTemplateFn func(ctx context.Context, authorID string, admin bool, input libraryService.WorkoutTemplateInput) (librarySchema.WorkoutTemplate, error)
	updateWorkoutTemplateFn func(ctx context.Context, authorID string, id uint, input libraryService.WorkoutTemplateInput) (librarySchema.WorkoutTemplate, error)
	deleteWorkoutTemplateFn func(ctx context.Context, authorID string, id uint) (librarySchema.WorkoutTemplate, error)
	applyWorkoutTemplateFn  func(ctx context.Context, authorID string, templateID uint, studentID, nameOverride string, dayOverride *uint) (workoutSchema.Workout, error)
	saveWorkoutAsTemplateFn func(ctx context.Context, authorID string, admin bool, studentID string, workoutID uint, nameOverride string) (librarySchema.WorkoutTemplate, error)
	listMealTemplatesFn     func(ctx context.Context, authorID string) ([]librarySchema.MealTemplate, error)
	getMealTemplateFn       func(ctx context.Context, authorID string, id uint) (librarySchema.MealTemplate, error)
	createMealTemplateFn    func(ctx context.Context, authorID string, admin bool, input libraryService.MealTemplateInput) (librarySchema.MealTemplate, error)
	updateMealTemplateFn    func(ctx context.Context, authorID string, id uint, input libraryService.MealTemplateInput) (librarySchema.MealTemplate, error)
	deleteMealTemplateFn    func(ctx context.Context, authorID string, id uint) (librarySchema.MealTemplate, error)
	applyMealTemplateFn     func(ctx context.Context, authorID string, templateID uint, studentID string) (dietSchema.Meal, error)
}

func (f *fakeService) unexpected(method string) {
	f.t.Fatalf("unexpected service call: %s", method)
}

func (f *fakeService) ListWorkoutTemplates(ctx context.Context, authorID string) ([]librarySchema.WorkoutTemplate, error) {
	if f.listWorkoutTemplatesFn == nil {
		f.unexpected("ListWorkoutTemplates")
	}
	return f.listWorkoutTemplatesFn(ctx, authorID)
}

func (f *fakeService) GetWorkoutTemplate(ctx context.Context, authorID string, id uint) (librarySchema.WorkoutTemplate, error) {
	if f.getWorkoutTemplateFn == nil {
		f.unexpected("GetWorkoutTemplate")
	}
	return f.getWorkoutTemplateFn(ctx, authorID, id)
}

func (f *fakeService) CreateWorkoutTemplate(ctx context.Context, authorID string, admin bool, input libraryService.WorkoutTemplateInput) (librarySchema.WorkoutTemplate, error) {
	if f.createWorkoutTemplateFn == nil {
		f.unexpected("CreateWorkoutTemplate")
	}
	return f.createWorkoutTemplateFn(ctx, authorID, admin, input)
}

func (f *fakeService) UpdateWorkoutTemplate(ctx context.Context, authorID string, id uint, input libraryService.WorkoutTemplateInput) (librarySchema.WorkoutTemplate, error) {
	if f.updateWorkoutTemplateFn == nil {
		f.unexpected("UpdateWorkoutTemplate")
	}
	return f.updateWorkoutTemplateFn(ctx, authorID, id, input)
}

func (f *fakeService) DeleteWorkoutTemplate(ctx context.Context, authorID string, id uint) (librarySchema.WorkoutTemplate, error) {
	if f.deleteWorkoutTemplateFn == nil {
		f.unexpected("DeleteWorkoutTemplate")
	}
	return f.deleteWorkoutTemplateFn(ctx, authorID, id)
}

func (f *fakeService) ApplyWorkoutTemplate(ctx context.Context, authorID string, templateID uint, studentID, nameOverride string, dayOverride *uint) (workoutSchema.Workout, error) {
	if f.applyWorkoutTemplateFn == nil {
		f.unexpected("ApplyWorkoutTemplate")
	}
	return f.applyWorkoutTemplateFn(ctx, authorID, templateID, studentID, nameOverride, dayOverride)
}

func (f *fakeService) SaveWorkoutAsTemplate(ctx context.Context, authorID string, admin bool, studentID string, workoutID uint, nameOverride string) (librarySchema.WorkoutTemplate, error) {
	if f.saveWorkoutAsTemplateFn == nil {
		f.unexpected("SaveWorkoutAsTemplate")
	}
	return f.saveWorkoutAsTemplateFn(ctx, authorID, admin, studentID, workoutID, nameOverride)
}

func (f *fakeService) ListMealTemplates(ctx context.Context, authorID string) ([]librarySchema.MealTemplate, error) {
	if f.listMealTemplatesFn == nil {
		f.unexpected("ListMealTemplates")
	}
	return f.listMealTemplatesFn(ctx, authorID)
}

func (f *fakeService) GetMealTemplate(ctx context.Context, authorID string, id uint) (librarySchema.MealTemplate, error) {
	if f.getMealTemplateFn == nil {
		f.unexpected("GetMealTemplate")
	}
	return f.getMealTemplateFn(ctx, authorID, id)
}

func (f *fakeService) CreateMealTemplate(ctx context.Context, authorID string, admin bool, input libraryService.MealTemplateInput) (librarySchema.MealTemplate, error) {
	if f.createMealTemplateFn == nil {
		f.unexpected("CreateMealTemplate")
	}
	return f.createMealTemplateFn(ctx, authorID, admin, input)
}

func (f *fakeService) UpdateMealTemplate(ctx context.Context, authorID string, id uint, input libraryService.MealTemplateInput) (librarySchema.MealTemplate, error) {
	if f.updateMealTemplateFn == nil {
		f.unexpected("UpdateMealTemplate")
	}
	return f.updateMealTemplateFn(ctx, authorID, id, input)
}

func (f *fakeService) DeleteMealTemplate(ctx context.Context, authorID string, id uint) (librarySchema.MealTemplate, error) {
	if f.deleteMealTemplateFn == nil {
		f.unexpected("DeleteMealTemplate")
	}
	return f.deleteMealTemplateFn(ctx, authorID, id)
}

func (f *fakeService) ApplyMealTemplate(ctx context.Context, authorID string, templateID uint, studentID string) (dietSchema.Meal, error) {
	if f.applyMealTemplateFn == nil {
		f.unexpected("ApplyMealTemplate")
	}
	return f.applyMealTemplateFn(ctx, authorID, templateID, studentID)
}

func setupLibraryEngine(t *testing.T, service Service) *gin.Engine {
	t.Helper()
	originalSvc := svc
	svc = service
	t.Cleanup(func() { svc = originalSvc })

	gin.SetMode(gin.TestMode)
	engine := gin.New()
	engine.Use(func(ctx *gin.Context) {
		ctx.Set("i18n", testLocalizer())
		ctx.Next()
	})
	engine.GET("/library/workouts", ListWorkoutTemplatesHandler)
	engine.POST("/library/workouts", CreateWorkoutTemplateHandler)
	engine.POST("/library/workouts/from-workout", SaveWorkoutTemplateFromWorkoutHandler)
	engine.GET("/library/workouts/:id", GetWorkoutTemplateHandler)
	engine.PUT("/library/workouts/:id", UpdateWorkoutTemplateHandler)
	engine.DELETE("/library/workouts/:id", DeleteWorkoutTemplateHandler)
	engine.POST("/library/workouts/:id/apply", ApplyWorkoutTemplateHandler)
	engine.GET("/library/meals", ListMealTemplatesHandler)
	engine.POST("/library/meals", CreateMealTemplateHandler)
	engine.GET("/library/meals/:id", GetMealTemplateHandler)
	engine.PUT("/library/meals/:id", UpdateMealTemplateHandler)
	engine.DELETE("/library/meals/:id", DeleteMealTemplateHandler)
	engine.POST("/library/meals/:id/apply", ApplyMealTemplateHandler)
	return engine
}

func setAuth(req *http.Request, userID string, roles ...string) {
	req.Header.Set(helper.UserIDHeader, userID)
	req.Header.Set(helper.UserRolesHeader, strings.Join(roles, ","))
}

func doRequest(engine *gin.Engine, method, path, body string, userID string, roles ...string) *httptest.ResponseRecorder {
	var request *http.Request
	if body == "" {
		request = httptest.NewRequest(method, path, nil)
	} else {
		request = httptest.NewRequest(method, path, strings.NewReader(body))
		request.Header.Set("Content-Type", "application/json")
	}
	if userID != "" {
		setAuth(request, userID, roles...)
	}
	recorder := httptest.NewRecorder()
	engine.ServeHTTP(recorder, request)
	return recorder
}

type templateEnvelope struct {
	Message string                  `json:"message"`
	Data    WorkoutTemplateResponse `json:"data"`
}

type workoutEnvelope struct {
	Message string                      `json:"message"`
	Data    workoutHandler.ResponseData `json:"data"`
}

type mealTemplateEnvelope struct {
	Message string               `json:"message"`
	Data    MealTemplateResponse `json:"data"`
}

type mealEnvelope struct {
	Message string                   `json:"message"`
	Data    dietHandler.ResponseData `json:"data"`
}

type errorEnvelope struct {
	Code    int    `json:"code"`
	Message string `json:"message"`
}

func decodeTemplate(t *testing.T, recorder *httptest.ResponseRecorder) WorkoutTemplateResponse {
	t.Helper()
	var envelope templateEnvelope
	if err := json.Unmarshal(recorder.Body.Bytes(), &envelope); err != nil {
		t.Fatalf("decode body %s: %v", recorder.Body.String(), err)
	}
	if envelope.Message != "ok" {
		t.Fatalf("expected message ok, got %q", envelope.Message)
	}
	return envelope.Data
}

func decodeMealTemplate(t *testing.T, recorder *httptest.ResponseRecorder) MealTemplateResponse {
	t.Helper()
	var envelope mealTemplateEnvelope
	if err := json.Unmarshal(recorder.Body.Bytes(), &envelope); err != nil {
		t.Fatalf("decode body %s: %v", recorder.Body.String(), err)
	}
	if envelope.Message != "ok" {
		t.Fatalf("expected message ok, got %q", envelope.Message)
	}
	return envelope.Data
}

func assertError(t *testing.T, recorder *httptest.ResponseRecorder, status int, message string) {
	t.Helper()
	if recorder.Code != status {
		t.Fatalf("expected status %d, got %d: %s", status, recorder.Code, recorder.Body.String())
	}
	var envelope errorEnvelope
	if err := json.Unmarshal(recorder.Body.Bytes(), &envelope); err != nil {
		t.Fatalf("decode error body %s: %v", recorder.Body.String(), err)
	}
	if envelope.Code != status {
		t.Fatalf("expected body code %d, got %d", status, envelope.Code)
	}
	if message != "" && envelope.Message != message {
		t.Fatalf("expected message %q, got %q (body %s)", message, envelope.Message, recorder.Body.String())
	}
}

func sampleWorkoutTemplate() librarySchema.WorkoutTemplate {
	return librarySchema.WorkoutTemplate{
		Name:      "Empurrar",
		AuthorID:  "pro-1",
		DayOfWeek: 2,
		Exercises: []librarySchema.WorkoutTemplateExercise{
			{ExerciseID: 10, Series: 4, Load: 20.5, RestSeconds: 90, Repetitions: 8, Notes: "nota", Position: 1, Technique: workoutSchema.TechniqueDropSet, TechniqueSets: 3, DropPercent: 20},
			{ExerciseID: 11, DurationSeconds: 600, Position: 2},
		},
	}
}

func TestLibraryRequiresCallerAndDomainRole(t *testing.T) {
	fake := &fakeService{t: t}
	engine := setupLibraryEngine(t, fake)

	recorder := doRequest(engine, http.MethodGet, "/library/workouts", "", "")
	assertError(t, recorder, http.StatusUnauthorized, "unauthorized")

	cases := []struct {
		method string
		path   string
		role   string
	}{
		{http.MethodGet, "/library/workouts", helper.RoleStudent},
		{http.MethodGet, "/library/workouts", helper.RoleNutritionist},
		{http.MethodGet, "/library/workouts", helper.RoleAdmin},
		{http.MethodPost, "/library/workouts", helper.RoleNutritionist},
		{http.MethodPost, "/library/workouts/from-workout", helper.RoleStudent},
		{http.MethodGet, "/library/workouts/1", helper.RoleNutritionist},
		{http.MethodPut, "/library/workouts/1", helper.RoleAdmin},
		{http.MethodDelete, "/library/workouts/1", helper.RoleStudent},
		{http.MethodPost, "/library/workouts/1/apply", helper.RoleAdmin},
		{http.MethodGet, "/library/meals", helper.RoleStudent},
		{http.MethodGet, "/library/meals", helper.RolePersonal},
		{http.MethodGet, "/library/meals", helper.RoleAdmin},
		{http.MethodPost, "/library/meals", helper.RolePersonal},
		{http.MethodPost, "/library/meals/1/apply", helper.RolePersonal},
	}
	for _, tc := range cases {
		recorder := doRequest(engine, tc.method, tc.path, "{}", "user-1", tc.role)
		assertError(t, recorder, http.StatusForbidden, "forbidden")
	}
}

func TestCreateWorkoutTemplateSuccessAndAdminFlag(t *testing.T) {
	fake := &fakeService{t: t}
	engine := setupLibraryEngine(t, fake)

	var capturedAuthor string
	var capturedAdmin bool
	var capturedInput libraryService.WorkoutTemplateInput
	fake.createWorkoutTemplateFn = func(_ context.Context, authorID string, admin bool, input libraryService.WorkoutTemplateInput) (librarySchema.WorkoutTemplate, error) {
		capturedAuthor = authorID
		capturedAdmin = admin
		capturedInput = input
		template := sampleWorkoutTemplate()
		template.ID = 7
		return template, nil
	}

	body := `{"name":"  Empurrar  ","day_of_week":2,"exercises":[{"exercise_id":10,"series":4,"load":20.5,"rest_seconds":90,"repetitions":8,"notes":"nota","technique":"drop_set","technique_sets":3,"drop_percent":20},{"exercise_id":11,"duration_seconds":600}]}`
	recorder := doRequest(engine, http.MethodPost, "/library/workouts", body, "pro-1", helper.RolePersonal)
	if recorder.Code != http.StatusOK {
		t.Fatalf("expected 200, got %d: %s", recorder.Code, recorder.Body.String())
	}
	if capturedAuthor != "pro-1" || capturedAdmin || capturedInput.Name != "  Empurrar  " || capturedInput.DayOfWeek != 2 {
		t.Fatalf("unexpected captured call: author=%q admin=%v input=%+v", capturedAuthor, capturedAdmin, capturedInput)
	}
	if len(capturedInput.Exercises) != 2 {
		t.Fatalf("expected 2 exercises, got %d", len(capturedInput.Exercises))
	}
	first := capturedInput.Exercises[0]
	if first.ExerciseID != 10 || first.Series != 4 || first.Load != 20.5 || first.RestSeconds != 90 || first.Repetitions != 8 ||
		first.Notes != "nota" || first.Position != 1 || first.Technique != workoutSchema.TechniqueDropSet ||
		first.TechniqueSets != 3 || first.DropPercent != 20 {
		t.Fatalf("first exercise not mapped: %+v", first)
	}
	if capturedInput.Exercises[1].ExerciseID != 11 || capturedInput.Exercises[1].DurationSeconds != 600 || capturedInput.Exercises[1].Position != 2 {
		t.Fatalf("second exercise not mapped: %+v", capturedInput.Exercises[1])
	}

	data := decodeTemplate(t, recorder)
	if data.ID != 7 || data.Name != "Empurrar" || data.AuthorID != "pro-1" || data.DayOfWeek != 2 || len(data.Exercises) != 2 {
		t.Fatalf("unexpected response: %+v", data)
	}
	exercise := data.Exercises[0]
	if exercise.ID != 10 || exercise.ExerciseID != 10 || exercise.Series != 4 || exercise.Load != 20.5 ||
		exercise.Position != 1 || exercise.Technique != workoutSchema.TechniqueDropSet || exercise.TechniqueSets != 3 || exercise.DropPercent != 20 {
		t.Fatalf("unexpected exercise response: %+v", exercise)
	}
	if data.Exercises[1].DurationSeconds != 600 || data.Exercises[1].Position != 2 {
		t.Fatalf("unexpected second exercise response: %+v", data.Exercises[1])
	}

	// CamelCase alias for dayOfWeek is accepted.
	fake.createWorkoutTemplateFn = func(_ context.Context, authorID string, admin bool, input libraryService.WorkoutTemplateInput) (librarySchema.WorkoutTemplate, error) {
		capturedAuthor = authorID
		capturedAdmin = admin
		capturedInput = input
		template := sampleWorkoutTemplate()
		template.ID = 8
		template.DayOfWeek = 3
		return template, nil
	}
	recorder = doRequest(engine, http.MethodPost, "/library/workouts", `{"name":"Camel","dayOfWeek":3,"exercises":[{"exercise_id":1,"series":1,"repetitions":1}]}`, "pro-1", helper.RolePersonal)
	if recorder.Code != http.StatusOK || capturedInput.DayOfWeek != 3 {
		t.Fatalf("dayOfWeek alias failed: code=%d day=%d body=%s", recorder.Code, capturedInput.DayOfWeek, recorder.Body.String())
	}

	// ADMIN with the domain role bypasses limits (admin flag forwarded).
	recorder = doRequest(engine, http.MethodPost, "/library/workouts", `{"name":"Admin","day_of_week":1,"exercises":[{"exercise_id":1,"series":1,"repetitions":1}]}`, "admin-1", helper.RolePersonal, helper.RoleAdmin)
	if recorder.Code != http.StatusOK {
		t.Fatalf("expected 200 for ADMIN+personal, got %d: %s", recorder.Code, recorder.Body.String())
	}
	if !capturedAdmin || capturedAuthor != "admin-1" {
		t.Fatalf("ADMIN flag not forwarded: author=%q admin=%v", capturedAuthor, capturedAdmin)
	}
}

func TestCreateWorkoutTemplateLimitExceededBodyIsExact(t *testing.T) {
	fake := &fakeService{t: t}
	engine := setupLibraryEngine(t, fake)
	fake.createWorkoutTemplateFn = func(context.Context, string, bool, libraryService.WorkoutTemplateInput) (librarySchema.WorkoutTemplate, error) {
		return librarySchema.WorkoutTemplate{}, &plan.LimitExceeded{
			Feature: helper.PlanFeatureWorkoutTemplates,
			Limit:   5,
			Current: 5,
			Message: "Limite de modelos de treino do plano gratuito atingido (5). Assine o plano pago para liberar modelos ilimitados.",
		}
	}
	recorder := doRequest(engine, http.MethodPost, "/library/workouts", `{"name":"M","day_of_week":1,"exercises":[{"exercise_id":1,"series":1,"repetitions":1}]}`, "pro-1", helper.RolePersonal)
	if recorder.Code != http.StatusPaymentRequired {
		t.Fatalf("expected 402, got %d: %s", recorder.Code, recorder.Body.String())
	}
	expected := `{"code":"PLAN_LIMIT_EXCEEDED","feature":"workoutTemplates","limit":5,"current":5,"message":"Limite de modelos de treino do plano gratuito atingido (5). Assine o plano pago para liberar modelos ilimitados."}`
	if recorder.Body.String() != expected {
		t.Fatalf("unexpected 402 body:\n got: %s\nwant: %s", recorder.Body.String(), expected)
	}
	if contentType := recorder.Header().Get("Content-Type"); contentType != "application/json; charset=utf-8" {
		t.Fatalf("unexpected content-type %q", contentType)
	}
}

func TestWorkoutTemplateValidationErrors(t *testing.T) {
	fake := &fakeService{t: t}
	engine := setupLibraryEngine(t, fake)

	cases := []struct {
		name   string
		method string
		path   string
		body   string
	}{
		{"empty name", http.MethodPost, "/library/workouts", `{"name":"  ","exercises":[{"exercise_id":1}]}`},
		{"long name", http.MethodPost, "/library/workouts", `{"name":"` + strings.Repeat("a", 121) + `","exercises":[{"exercise_id":1}]}`},
		{"day above 7", http.MethodPost, "/library/workouts", `{"name":"ok","day_of_week":8,"exercises":[{"exercise_id":1}]}`},
		{"camel day above 7", http.MethodPost, "/library/workouts", `{"name":"ok","dayOfWeek":9,"exercises":[{"exercise_id":1}]}`},
		{"no exercises", http.MethodPost, "/library/workouts", `{"name":"ok"}`},
		{"invalid technique", http.MethodPost, "/library/workouts", `{"name":"ok","exercises":[{"exercise_id":1,"technique":"x"}]}`},
		{"invalid json", http.MethodPost, "/library/workouts", `{`},
		{"update empty name", http.MethodPut, "/library/workouts/1", `{"name":"","exercises":[{"exercise_id":1}]}`},
		{"update no exercises", http.MethodPut, "/library/workouts/1", `{"name":"ok"}`},
		{"update invalid exercise data", http.MethodPut, "/library/workouts/1", `{"name":"ok","exercises":[{"exercise_id":1,"technique":"bi_set","technique_group":0}]}`},
	}
	for _, tc := range cases {
		recorder := doRequest(engine, tc.method, tc.path, tc.body, "pro-1", helper.RolePersonal)
		if recorder.Code != http.StatusBadRequest {
			t.Fatalf("%s: expected 400, got %d: %s", tc.name, recorder.Code, recorder.Body.String())
		}
	}
}

func TestWorkoutTemplateCRUDAndErrorMapping(t *testing.T) {
	fake := &fakeService{t: t}
	engine := setupLibraryEngine(t, fake)

	// List success.
	fake.listWorkoutTemplatesFn = func(_ context.Context, authorID string) ([]librarySchema.WorkoutTemplate, error) {
		if authorID != "pro-1" {
			t.Fatalf("unexpected author %q", authorID)
		}
		template := sampleWorkoutTemplate()
		template.ID = 7
		return []librarySchema.WorkoutTemplate{template}, nil
	}
	recorder := doRequest(engine, http.MethodGet, "/library/workouts", "", "pro-1", helper.RolePersonal)
	if recorder.Code != http.StatusOK {
		t.Fatalf("list failed: %d %s", recorder.Code, recorder.Body.String())
	}
	var listEnvelope struct {
		Message string                    `json:"message"`
		Data    []WorkoutTemplateResponse `json:"data"`
	}
	if err := json.Unmarshal(recorder.Body.Bytes(), &listEnvelope); err != nil || len(listEnvelope.Data) != 1 || listEnvelope.Data[0].ID != 7 {
		t.Fatalf("unexpected list body %s: %v", recorder.Body.String(), err)
	}

	// Invalid id never reaches the service.
	for _, path := range []string{"/library/workouts/abc", "/library/workouts/0", "/library/workouts/-1"} {
		recorder = doRequest(engine, http.MethodGet, path, "", "pro-1", helper.RolePersonal)
		assertError(t, recorder, http.StatusBadRequest, "invalid id")
	}

	// Get success.
	fake.getWorkoutTemplateFn = func(_ context.Context, authorID string, id uint) (librarySchema.WorkoutTemplate, error) {
		if authorID != "pro-1" || id != 7 {
			t.Fatalf("unexpected get args %q %d", authorID, id)
		}
		template := sampleWorkoutTemplate()
		template.ID = 7
		return template, nil
	}
	recorder = doRequest(engine, http.MethodGet, "/library/workouts/7", "", "pro-1", helper.RolePersonal)
	if recorder.Code != http.StatusOK || decodeTemplate(t, recorder).ID != 7 {
		t.Fatalf("get failed: %d %s", recorder.Code, recorder.Body.String())
	}

	// Update success.
	fake.updateWorkoutTemplateFn = func(_ context.Context, authorID string, id uint, input libraryService.WorkoutTemplateInput) (librarySchema.WorkoutTemplate, error) {
		if authorID != "pro-1" || id != 7 || input.Name != "Novo" || len(input.Exercises) != 1 {
			t.Fatalf("unexpected update args %q %d %+v", authorID, id, input)
		}
		return librarySchema.WorkoutTemplate{Name: "Novo", AuthorID: "pro-1", DayOfWeek: 1, Exercises: []librarySchema.WorkoutTemplateExercise{{ExerciseID: 1, Position: 1}}}, nil
	}
	recorder = doRequest(engine, http.MethodPut, "/library/workouts/7", `{"name":"Novo","day_of_week":1,"exercises":[{"exercise_id":1,"series":2,"repetitions":3}]}`, "pro-1", helper.RolePersonal)
	if recorder.Code != http.StatusOK || decodeTemplate(t, recorder).Name != "Novo" {
		t.Fatalf("update failed: %d %s", recorder.Code, recorder.Body.String())
	}

	// Delete success.
	fake.deleteWorkoutTemplateFn = func(_ context.Context, authorID string, id uint) (librarySchema.WorkoutTemplate, error) {
		if authorID != "pro-1" || id != 7 {
			t.Fatalf("unexpected delete args %q %d", authorID, id)
		}
		template := sampleWorkoutTemplate()
		template.ID = 7
		return template, nil
	}
	recorder = doRequest(engine, http.MethodDelete, "/library/workouts/7", "", "pro-1", helper.RolePersonal)
	if recorder.Code != http.StatusOK || decodeTemplate(t, recorder).ID != 7 {
		t.Fatalf("delete failed: %d %s", recorder.Code, recorder.Body.String())
	}

	// Error mapping.
	errorCases := []struct {
		name    string
		err     error
		status  int
		message string
	}{
		{"not found", libraryService.ErrNotFound, http.StatusNotFound, "not found"},
		{"already exists", libraryService.ErrAlreadyExists, http.StatusBadRequest, "already exists"},
		{"day conflict", libraryService.ErrDayConflict, http.StatusBadRequest, "dayOfWeek already has a workout"},
		{"invalid exercise", libraryService.ErrInvalidExercise, http.StatusBadRequest, "invalid exercise"},
		{"invalid food", libraryService.ErrInvalidFood, http.StatusBadRequest, "invalid food"},
		{"invalid input", libraryService.ErrInvalidInput, http.StatusBadRequest, "invalid input"},
		{"generic", errors.New("boom secret"), http.StatusInternalServerError, "generic error"},
	}
	for _, tc := range errorCases {
		fake.createWorkoutTemplateFn = func(context.Context, string, bool, libraryService.WorkoutTemplateInput) (librarySchema.WorkoutTemplate, error) {
			return librarySchema.WorkoutTemplate{}, tc.err
		}
		recorder := doRequest(engine, http.MethodPost, "/library/workouts", `{"name":"ok","exercises":[{"exercise_id":1,"series":1,"repetitions":1}]}`, "pro-1", helper.RolePersonal)
		assertError(t, recorder, tc.status, tc.message)
		if strings.Contains(recorder.Body.String(), "boom secret") {
			t.Fatalf("internal error leaked: %s", recorder.Body.String())
		}
	}

	// Get/update/delete not found also map to 404.
	fake.getWorkoutTemplateFn = func(context.Context, string, uint) (librarySchema.WorkoutTemplate, error) {
		return librarySchema.WorkoutTemplate{}, libraryService.ErrNotFound
	}
	assertError(t, doRequest(engine, http.MethodGet, "/library/workouts/7", "", "pro-1", helper.RolePersonal), http.StatusNotFound, "not found")
	fake.deleteWorkoutTemplateFn = func(context.Context, string, uint) (librarySchema.WorkoutTemplate, error) {
		return librarySchema.WorkoutTemplate{}, libraryService.ErrNotFound
	}
	assertError(t, doRequest(engine, http.MethodDelete, "/library/workouts/7", "", "pro-1", helper.RolePersonal), http.StatusNotFound, "not found")
}

func stubWriteTarget(t *testing.T, fn func(caller helper.Caller, requested string, domain link.Domain) (string, *accessService.Denied)) {
	t.Helper()
	original := writeTarget
	writeTarget = fn
	t.Cleanup(func() { writeTarget = original })
}

func TestApplyWorkoutTemplateHandler(t *testing.T) {
	fake := &fakeService{t: t}
	engine := setupLibraryEngine(t, fake)

	var targetCaller helper.Caller
	var targetRequested string
	var targetDomain link.Domain
	stubWriteTarget(t, func(caller helper.Caller, requested string, domain link.Domain) (string, *accessService.Denied) {
		targetCaller = caller
		targetRequested = requested
		targetDomain = domain
		return requested, nil
	})

	var gotAuthor, gotStudent, gotName string
	var gotTemplateID uint
	var gotDay *uint
	fake.applyWorkoutTemplateFn = func(_ context.Context, authorID string, templateID uint, studentID, nameOverride string, dayOverride *uint) (workoutSchema.Workout, error) {
		gotAuthor = authorID
		gotTemplateID = templateID
		gotStudent = studentID
		gotName = nameOverride
		gotDay = dayOverride
		day := uint(0)
		if dayOverride != nil {
			day = *dayOverride
		}
		return workoutSchema.Workout{
			Name:      nameOverride,
			StudentID: studentID,
			AuthorID:  authorID,
			DayOfWeek: day,
			Exercises: []workoutSchema.ExerciseWorkout{{ExerciseID: 10, Series: 3, Position: 1}},
		}, nil
	}

	recorder := doRequest(engine, http.MethodPost, "/library/workouts/7/apply?student_id=student-1", `{"name":"Custom","dayOfWeek":4}`, "pro-1", helper.RolePersonal)
	if recorder.Code != http.StatusOK {
		t.Fatalf("expected 200, got %d: %s", recorder.Code, recorder.Body.String())
	}
	if targetCaller.ID != "pro-1" || !targetCaller.HasRole(helper.RolePersonal) || targetRequested != "student-1" || targetDomain != link.DomainPersonal {
		t.Fatalf("unexpected writeTarget call: caller=%+v requested=%q domain=%q", targetCaller, targetRequested, targetDomain)
	}
	if gotAuthor != "pro-1" || gotTemplateID != 7 || gotStudent != "student-1" || gotName != "Custom" || gotDay == nil || *gotDay != 4 {
		t.Fatalf("unexpected service args: author=%q id=%d student=%q name=%q day=%v", gotAuthor, gotTemplateID, gotStudent, gotName, gotDay)
	}
	var envelope workoutEnvelope
	if err := json.Unmarshal(recorder.Body.Bytes(), &envelope); err != nil {
		t.Fatalf("decode body %s: %v", recorder.Body.String(), err)
	}
	if envelope.Message != "ok" || envelope.Data.Name != "Custom" || envelope.Data.DayOfWeek != 4 ||
		envelope.Data.StudentID != "student-1" || envelope.Data.AuthorID != "pro-1" ||
		len(envelope.Data.Exercises) != 1 || envelope.Data.Exercises[0].ID != 10 {
		t.Fatalf("unexpected apply response: %+v", envelope)
	}

	// Body student_id works without query; snake day alias and empty body work.
	stubWriteTarget(t, func(caller helper.Caller, requested string, domain link.Domain) (string, *accessService.Denied) {
		targetRequested = requested
		targetDomain = domain
		return requested, nil
	})
	recorder = doRequest(engine, http.MethodPost, "/library/workouts/7/apply", `{"student_id":"student-2","day_of_week":0}`, "pro-1", helper.RolePersonal)
	if recorder.Code != http.StatusOK || targetRequested != "student-2" || targetDomain != link.DomainPersonal || gotDay == nil || *gotDay != 0 {
		t.Fatalf("body student_id/day_of_week failed: code=%d requested=%q day=%v body=%s", recorder.Code, targetRequested, gotDay, recorder.Body.String())
	}

	// Empty body with query student_id is accepted.
	recorder = doRequest(engine, http.MethodPost, "/library/workouts/7/apply?student_id=student-3", "", "pro-1", helper.RolePersonal)
	if recorder.Code != http.StatusOK || targetRequested != "student-3" || gotName != "" || gotDay != nil {
		t.Fatalf("empty body apply failed: code=%d requested=%q name=%q day=%v", recorder.Code, targetRequested, gotName, gotDay)
	}

	// Missing student_id is a 400.
	assertError(t, doRequest(engine, http.MethodPost, "/library/workouts/7/apply", `{"name":"x"}`, "pro-1", helper.RolePersonal), http.StatusBadRequest, "param: student_id (type: string) is required")

	// Invalid id and invalid payload are 400.
	assertError(t, doRequest(engine, http.MethodPost, "/library/workouts/abc/apply?student_id=s", `{}`, "pro-1", helper.RolePersonal), http.StatusBadRequest, "invalid id")
	assertError(t, doRequest(engine, http.MethodPost, "/library/workouts/7/apply?student_id=s", `{"name":"`+strings.Repeat("a", 121)+`"}`, "pro-1", helper.RolePersonal), http.StatusBadRequest, "")
	assertError(t, doRequest(engine, http.MethodPost, "/library/workouts/7/apply?student_id=s", `{"day_of_week":8}`, "pro-1", helper.RolePersonal), http.StatusBadRequest, "")
	assertError(t, doRequest(engine, http.MethodPost, "/library/workouts/7/apply?student_id=s", `{`, "pro-1", helper.RolePersonal), http.StatusBadRequest, "")

	// Link/access denied statuses are forwarded.
	for _, status := range []int{http.StatusForbidden, http.StatusNotFound, http.StatusServiceUnavailable} {
		deniedStatus := status
		stubWriteTarget(t, func(caller helper.Caller, requested string, domain link.Domain) (string, *accessService.Denied) {
			return "", &accessService.Denied{Status: deniedStatus}
		})
		recorder = doRequest(engine, http.MethodPost, "/library/workouts/7/apply?student_id=student-1", `{}`, "pro-1", helper.RolePersonal)
		if recorder.Code != status {
			t.Fatalf("expected status %d from writeTarget, got %d: %s", status, recorder.Code, recorder.Body.String())
		}
	}

	// Service error mapping on apply.
	stubWriteTarget(t, func(caller helper.Caller, requested string, domain link.Domain) (string, *accessService.Denied) {
		return requested, nil
	})
	fake.applyWorkoutTemplateFn = func(context.Context, string, uint, string, string, *uint) (workoutSchema.Workout, error) {
		return workoutSchema.Workout{}, libraryService.ErrDayConflict
	}
	assertError(t, doRequest(engine, http.MethodPost, "/library/workouts/7/apply?student_id=student-1", `{}`, "pro-1", helper.RolePersonal), http.StatusBadRequest, "dayOfWeek already has a workout")

	fake.applyWorkoutTemplateFn = func(context.Context, string, uint, string, string, *uint) (workoutSchema.Workout, error) {
		return workoutSchema.Workout{}, libraryService.ErrAlreadyExists
	}
	assertError(t, doRequest(engine, http.MethodPost, "/library/workouts/7/apply?student_id=student-1", `{}`, "pro-1", helper.RolePersonal), http.StatusBadRequest, "already exists")

	fake.applyWorkoutTemplateFn = func(context.Context, string, uint, string, string, *uint) (workoutSchema.Workout, error) {
		return workoutSchema.Workout{}, libraryService.ErrNotFound
	}
	assertError(t, doRequest(engine, http.MethodPost, "/library/workouts/7/apply?student_id=student-1", `{}`, "pro-1", helper.RolePersonal), http.StatusNotFound, "not found")
}

func TestSaveWorkoutTemplateFromWorkoutHandler(t *testing.T) {
	fake := &fakeService{t: t}
	engine := setupLibraryEngine(t, fake)

	var targetDomain link.Domain
	var targetRequested string
	stubWriteTarget(t, func(caller helper.Caller, requested string, domain link.Domain) (string, *accessService.Denied) {
		targetRequested = requested
		targetDomain = domain
		return requested, nil
	})

	var gotAuthor, gotStudent, gotName string
	var gotAdmin bool
	var gotWorkoutID uint
	fake.saveWorkoutAsTemplateFn = func(_ context.Context, authorID string, admin bool, studentID string, workoutID uint, nameOverride string) (librarySchema.WorkoutTemplate, error) {
		gotAuthor = authorID
		gotAdmin = admin
		gotStudent = studentID
		gotWorkoutID = workoutID
		gotName = nameOverride
		template := sampleWorkoutTemplate()
		template.ID = 12
		return template, nil
	}

	recorder := doRequest(engine, http.MethodPost, "/library/workouts/from-workout", `{"workout_id":33,"student_id":"student-1","name":"Modelo"}`, "pro-1", helper.RolePersonal)
	if recorder.Code != http.StatusOK {
		t.Fatalf("expected 200, got %d: %s", recorder.Code, recorder.Body.String())
	}
	if targetRequested != "student-1" || targetDomain != link.DomainPersonal {
		t.Fatalf("unexpected writeTarget args: requested=%q domain=%q", targetRequested, targetDomain)
	}
	if gotAuthor != "pro-1" || gotAdmin || gotStudent != "student-1" || gotWorkoutID != 33 || gotName != "Modelo" {
		t.Fatalf("unexpected service args: author=%q admin=%v student=%q workout=%d name=%q", gotAuthor, gotAdmin, gotStudent, gotWorkoutID, gotName)
	}
	if data := decodeTemplate(t, recorder); data.ID != 12 {
		t.Fatalf("unexpected response %+v", data)
	}

	// Query student_id overrides the body.
	recorder = doRequest(engine, http.MethodPost, "/library/workouts/from-workout?student_id=student-query", `{"workout_id":33,"student_id":"student-body"}`, "pro-1", helper.RolePersonal)
	if recorder.Code != http.StatusOK || targetRequested != "student-query" || gotStudent != "student-query" {
		t.Fatalf("query student_id should win: code=%d requested=%q student=%q", recorder.Code, targetRequested, gotStudent)
	}

	// ADMIN flag is forwarded when the caller has the domain role and ADMIN.
	recorder = doRequest(engine, http.MethodPost, "/library/workouts/from-workout", `{"workout_id":33,"student_id":"student-1"}`, "admin-1", helper.RolePersonal, helper.RoleAdmin)
	if recorder.Code != http.StatusOK || !gotAdmin || gotAuthor != "admin-1" {
		t.Fatalf("ADMIN flag not forwarded: code=%d admin=%v author=%q", recorder.Code, gotAdmin, gotAuthor)
	}

	// Validation errors.
	assertError(t, doRequest(engine, http.MethodPost, "/library/workouts/from-workout", `{"workout_id":0,"student_id":"student-1"}`, "pro-1", helper.RolePersonal), http.StatusBadRequest, "")
	assertError(t, doRequest(engine, http.MethodPost, "/library/workouts/from-workout", `{"workout_id":1,"student_id":"student-1","name":"`+strings.Repeat("a", 121)+`"}`, "pro-1", helper.RolePersonal), http.StatusBadRequest, "")
	assertError(t, doRequest(engine, http.MethodPost, "/library/workouts/from-workout", `{"workout_id":1}`, "pro-1", helper.RolePersonal), http.StatusBadRequest, "param: student_id (type: string) is required")

	// Denied link.
	stubWriteTarget(t, func(caller helper.Caller, requested string, domain link.Domain) (string, *accessService.Denied) {
		return "", &accessService.Denied{Status: http.StatusNotFound}
	})
	assertError(t, doRequest(engine, http.MethodPost, "/library/workouts/from-workout", `{"workout_id":1,"student_id":"student-1"}`, "pro-1", helper.RolePersonal), http.StatusNotFound, "not found")

	// 402 from the service with exact body.
	stubWriteTarget(t, func(caller helper.Caller, requested string, domain link.Domain) (string, *accessService.Denied) {
		return requested, nil
	})
	fake.saveWorkoutAsTemplateFn = func(context.Context, string, bool, string, uint, string) (librarySchema.WorkoutTemplate, error) {
		return librarySchema.WorkoutTemplate{}, &plan.LimitExceeded{
			Feature: helper.PlanFeatureWorkoutTemplates,
			Limit:   5,
			Current: 5,
			Message: "Limite de modelos de treino do plano gratuito atingido (5). Assine o plano pago para liberar modelos ilimitados.",
		}
	}
	recorder = doRequest(engine, http.MethodPost, "/library/workouts/from-workout", `{"workout_id":1,"student_id":"student-1"}`, "pro-1", helper.RolePersonal)
	if recorder.Code != http.StatusPaymentRequired {
		t.Fatalf("expected 402, got %d: %s", recorder.Code, recorder.Body.String())
	}
	expected := `{"code":"PLAN_LIMIT_EXCEEDED","feature":"workoutTemplates","limit":5,"current":5,"message":"Limite de modelos de treino do plano gratuito atingido (5). Assine o plano pago para liberar modelos ilimitados."}`
	if recorder.Body.String() != expected {
		t.Fatalf("unexpected 402 body: %s", recorder.Body.String())
	}

	// Not found source workout.
	fake.saveWorkoutAsTemplateFn = func(context.Context, string, bool, string, uint, string) (librarySchema.WorkoutTemplate, error) {
		return librarySchema.WorkoutTemplate{}, libraryService.ErrNotFound
	}
	assertError(t, doRequest(engine, http.MethodPost, "/library/workouts/from-workout", `{"workout_id":1,"student_id":"student-1"}`, "pro-1", helper.RolePersonal), http.StatusNotFound, "not found")
}

func sampleMealTemplate() librarySchema.MealTemplate {
	return librarySchema.MealTemplate{
		Name:     "Café",
		Hour:     "08:00",
		AuthorID: "nutri-1",
		Foods: []librarySchema.MealTemplateFood{
			{
				FoodID:      3,
				Quantity:    100,
				Observation: "cozido",
				Position:    1,
				Food: dietSchema.Food{
					Name:         "Ovo",
					Calories:     143,
					Protein:      12.6,
					PortionLabel: "unidade",
					PortionGrams: 50,
				},
			},
		},
	}
}

func TestMealTemplateCRUDAndValidation(t *testing.T) {
	fake := &fakeService{t: t}
	engine := setupLibraryEngine(t, fake)

	// List success with food macros/portion.
	fake.listMealTemplatesFn = func(_ context.Context, authorID string) ([]librarySchema.MealTemplate, error) {
		if authorID != "nutri-1" {
			t.Fatalf("unexpected author %q", authorID)
		}
		template := sampleMealTemplate()
		template.ID = 9
		return []librarySchema.MealTemplate{template}, nil
	}
	recorder := doRequest(engine, http.MethodGet, "/library/meals", "", "nutri-1", helper.RoleNutritionist)
	if recorder.Code != http.StatusOK {
		t.Fatalf("list failed: %d %s", recorder.Code, recorder.Body.String())
	}
	var listEnvelope struct {
		Message string                 `json:"message"`
		Data    []MealTemplateResponse `json:"data"`
	}
	if err := json.Unmarshal(recorder.Body.Bytes(), &listEnvelope); err != nil || len(listEnvelope.Data) != 1 {
		t.Fatalf("unexpected list body %s: %v", recorder.Body.String(), err)
	}
	food := listEnvelope.Data[0].Foods[0]
	if listEnvelope.Data[0].ID != 9 || food.TagID != 3 || food.FoodID != 3 || food.FoodName != "Ovo" ||
		food.Quantity != 100 || food.Observation != "cozido" || food.Calories != 143 ||
		food.PortionLabel != "unidade" || food.PortionGrams != 50 || food.Position != 1 {
		t.Fatalf("unexpected meal template response: %+v", listEnvelope.Data[0])
	}

	// Create success: inputs mapped with position.
	var capturedInput libraryService.MealTemplateInput
	var capturedAuthor string
	var capturedAdmin bool
	fake.createMealTemplateFn = func(_ context.Context, authorID string, admin bool, input libraryService.MealTemplateInput) (librarySchema.MealTemplate, error) {
		capturedAuthor = authorID
		capturedAdmin = admin
		capturedInput = input
		template := sampleMealTemplate()
		template.ID = 9
		return template, nil
	}
	recorder = doRequest(engine, http.MethodPost, "/library/meals", `{"name":"Café","hour":"08:00","foods":[{"food_id":3,"quantity":100,"observation":"cozido"},{"food_id":4,"quantity":50}]}`, "nutri-1", helper.RoleNutritionist)
	if recorder.Code != http.StatusOK {
		t.Fatalf("create failed: %d %s", recorder.Code, recorder.Body.String())
	}
	if capturedAuthor != "nutri-1" || capturedAdmin || capturedInput.Name != "Café" || capturedInput.Hour != "08:00" {
		t.Fatalf("unexpected create args: author=%q admin=%v input=%+v", capturedAuthor, capturedAdmin, capturedInput)
	}
	if len(capturedInput.Foods) != 2 || capturedInput.Foods[0].FoodID != 3 || capturedInput.Foods[0].Quantity != 100 ||
		capturedInput.Foods[0].Observation != "cozido" || capturedInput.Foods[0].Position != 1 ||
		capturedInput.Foods[1].FoodID != 4 || capturedInput.Foods[1].Position != 2 {
		t.Fatalf("foods not mapped: %+v", capturedInput.Foods)
	}
	if data := decodeMealTemplate(t, recorder); data.ID != 9 || data.Name != "Café" {
		t.Fatalf("unexpected create response %+v", data)
	}

	// ADMIN flag forwarded for meal creation.
	recorder = doRequest(engine, http.MethodPost, "/library/meals", `{"name":"Café","hour":"08:00","foods":[{"food_id":3,"quantity":100}]}`, "admin-1", helper.RoleNutritionist, helper.RoleAdmin)
	if recorder.Code != http.StatusOK || !capturedAdmin || capturedAuthor != "admin-1" {
		t.Fatalf("ADMIN flag not forwarded: code=%d admin=%v author=%q", recorder.Code, capturedAdmin, capturedAuthor)
	}

	// Validation errors.
	fake.createMealTemplateFn = nil
	fake.updateMealTemplateFn = nil
	validationCases := []struct {
		name   string
		method string
		path   string
		body   string
	}{
		{"empty name", http.MethodPost, "/library/meals", `{"name":" ","hour":"08:00","foods":[{"food_id":1}]}`},
		{"long name", http.MethodPost, "/library/meals", `{"name":"` + strings.Repeat("a", 121) + `","hour":"08:00","foods":[{"food_id":1}]}`},
		{"empty hour", http.MethodPost, "/library/meals", `{"name":"ok","hour":"  ","foods":[{"food_id":1}]}`},
		{"no foods", http.MethodPost, "/library/meals", `{"name":"ok","hour":"08:00"}`},
		{"invalid json", http.MethodPost, "/library/meals", `{`},
		{"update empty name", http.MethodPut, "/library/meals/9", `{"name":"","hour":"08:00","foods":[{"food_id":1}]}`},
		{"update no foods", http.MethodPut, "/library/meals/9", `{"name":"ok","hour":"08:00"}`},
	}
	for _, tc := range validationCases {
		recorder := doRequest(engine, tc.method, tc.path, tc.body, "nutri-1", helper.RoleNutritionist)
		if recorder.Code != http.StatusBadRequest {
			t.Fatalf("%s: expected 400, got %d: %s", tc.name, recorder.Code, recorder.Body.String())
		}
	}

	// Invalid id / get success / update success / delete success.
	assertError(t, doRequest(engine, http.MethodGet, "/library/meals/abc", "", "nutri-1", helper.RoleNutritionist), http.StatusBadRequest, "invalid id")

	fake.getMealTemplateFn = func(_ context.Context, authorID string, id uint) (librarySchema.MealTemplate, error) {
		if authorID != "nutri-1" || id != 9 {
			t.Fatalf("unexpected get args %q %d", authorID, id)
		}
		template := sampleMealTemplate()
		template.ID = 9
		return template, nil
	}
	recorder = doRequest(engine, http.MethodGet, "/library/meals/9", "", "nutri-1", helper.RoleNutritionist)
	if recorder.Code != http.StatusOK || decodeMealTemplate(t, recorder).ID != 9 {
		t.Fatalf("get failed: %d %s", recorder.Code, recorder.Body.String())
	}

	fake.updateMealTemplateFn = func(_ context.Context, authorID string, id uint, input libraryService.MealTemplateInput) (librarySchema.MealTemplate, error) {
		if authorID != "nutri-1" || id != 9 || input.Name != "Almoço" || input.Hour != "12:00" || len(input.Foods) != 1 {
			t.Fatalf("unexpected update args %q %d %+v", authorID, id, input)
		}
		return librarySchema.MealTemplate{Name: "Almoço", Hour: "12:00", AuthorID: "nutri-1", Foods: []librarySchema.MealTemplateFood{{FoodID: 3, Position: 1}}}, nil
	}
	recorder = doRequest(engine, http.MethodPut, "/library/meals/9", `{"name":"Almoço","hour":"12:00","foods":[{"food_id":3,"quantity":100}]}`, "nutri-1", helper.RoleNutritionist)
	if recorder.Code != http.StatusOK || decodeMealTemplate(t, recorder).Name != "Almoço" {
		t.Fatalf("update failed: %d %s", recorder.Code, recorder.Body.String())
	}

	fake.deleteMealTemplateFn = func(_ context.Context, authorID string, id uint) (librarySchema.MealTemplate, error) {
		if authorID != "nutri-1" || id != 9 {
			t.Fatalf("unexpected delete args %q %d", authorID, id)
		}
		template := sampleMealTemplate()
		template.ID = 9
		return template, nil
	}
	recorder = doRequest(engine, http.MethodDelete, "/library/meals/9", "", "nutri-1", helper.RoleNutritionist)
	if recorder.Code != http.StatusOK || decodeMealTemplate(t, recorder).ID != 9 {
		t.Fatalf("delete failed: %d %s", recorder.Code, recorder.Body.String())
	}

	// Error mapping including 402 exact body.
	fake.createMealTemplateFn = func(context.Context, string, bool, libraryService.MealTemplateInput) (librarySchema.MealTemplate, error) {
		return librarySchema.MealTemplate{}, libraryService.ErrInvalidFood
	}
	assertError(t, doRequest(engine, http.MethodPost, "/library/meals", `{"name":"ok","hour":"08:00","foods":[{"food_id":99}]}`, "nutri-1", helper.RoleNutritionist), http.StatusBadRequest, "invalid food")

	fake.createMealTemplateFn = func(context.Context, string, bool, libraryService.MealTemplateInput) (librarySchema.MealTemplate, error) {
		return librarySchema.MealTemplate{}, &plan.LimitExceeded{
			Feature: helper.PlanFeatureMealTemplates,
			Limit:   5,
			Current: 5,
			Message: "Limite de modelos de refeição do plano gratuito atingido (5). Assine o plano pago para liberar modelos ilimitados.",
		}
	}
	recorder = doRequest(engine, http.MethodPost, "/library/meals", `{"name":"ok","hour":"08:00","foods":[{"food_id":3}]}`, "nutri-1", helper.RoleNutritionist)
	if recorder.Code != http.StatusPaymentRequired {
		t.Fatalf("expected 402, got %d: %s", recorder.Code, recorder.Body.String())
	}
	expected := `{"code":"PLAN_LIMIT_EXCEEDED","feature":"mealTemplates","limit":5,"current":5,"message":"Limite de modelos de refeição do plano gratuito atingido (5). Assine o plano pago para liberar modelos ilimitados."}`
	if recorder.Body.String() != expected {
		t.Fatalf("unexpected 402 body:\n got: %s\nwant: %s", recorder.Body.String(), expected)
	}

	fake.getMealTemplateFn = func(context.Context, string, uint) (librarySchema.MealTemplate, error) {
		return librarySchema.MealTemplate{}, libraryService.ErrNotFound
	}
	assertError(t, doRequest(engine, http.MethodGet, "/library/meals/9", "", "nutri-1", helper.RoleNutritionist), http.StatusNotFound, "not found")
	fake.deleteMealTemplateFn = func(context.Context, string, uint) (librarySchema.MealTemplate, error) {
		return librarySchema.MealTemplate{}, libraryService.ErrNotFound
	}
	assertError(t, doRequest(engine, http.MethodDelete, "/library/meals/9", "", "nutri-1", helper.RoleNutritionist), http.StatusNotFound, "not found")
}

func TestApplyMealTemplateHandler(t *testing.T) {
	fake := &fakeService{t: t}
	engine := setupLibraryEngine(t, fake)

	var targetCaller helper.Caller
	var targetRequested string
	var targetDomain link.Domain
	stubWriteTarget(t, func(caller helper.Caller, requested string, domain link.Domain) (string, *accessService.Denied) {
		targetCaller = caller
		targetRequested = requested
		targetDomain = domain
		return requested, nil
	})

	var gotAuthor, gotStudent string
	var gotTemplateID uint
	fake.applyMealTemplateFn = func(_ context.Context, authorID string, templateID uint, studentID string) (dietSchema.Meal, error) {
		gotAuthor = authorID
		gotTemplateID = templateID
		gotStudent = studentID
		return dietSchema.Meal{
			Name:      "Café",
			Hour:      "08:00",
			StudentID: studentID,
			AuthorID:  authorID,
			Foods: []dietSchema.MealFood{
				{
					MealFood:    3,
					Quantity:    100,
					Observation: "cozido",
					Food:        dietSchema.Food{Name: "Ovo"},
				},
			},
		}, nil
	}

	recorder := doRequest(engine, http.MethodPost, "/library/meals/9/apply?student_id=student-1", `{}`, "nutri-1", helper.RoleNutritionist)
	if recorder.Code != http.StatusOK {
		t.Fatalf("expected 200, got %d: %s", recorder.Code, recorder.Body.String())
	}
	if targetCaller.ID != "nutri-1" || !targetCaller.HasRole(helper.RoleNutritionist) || targetRequested != "student-1" || targetDomain != link.DomainNutritionist {
		t.Fatalf("unexpected writeTarget call: caller=%+v requested=%q domain=%q", targetCaller, targetRequested, targetDomain)
	}
	if gotAuthor != "nutri-1" || gotTemplateID != 9 || gotStudent != "student-1" {
		t.Fatalf("unexpected service args: author=%q id=%d student=%q", gotAuthor, gotTemplateID, gotStudent)
	}
	var envelope mealEnvelope
	if err := json.Unmarshal(recorder.Body.Bytes(), &envelope); err != nil {
		t.Fatalf("decode body %s: %v", recorder.Body.String(), err)
	}
	if envelope.Message != "ok" || envelope.Data.Name != "Café" || envelope.Data.Hour != "08:00" ||
		envelope.Data.StudentID != "student-1" || envelope.Data.AuthorID != "nutri-1" ||
		len(envelope.Data.Foods) != 1 || envelope.Data.Foods[0].FoodID != 3 || envelope.Data.Foods[0].FoodName != "Ovo" ||
		envelope.Data.Foods[0].Quantity != 100 || envelope.Data.Foods[0].Observation != "cozido" {
		t.Fatalf("unexpected apply meal response: %+v", envelope)
	}

	// Body student_id works without query; empty body is accepted.
	recorder = doRequest(engine, http.MethodPost, "/library/meals/9/apply", `{"student_id":"student-2"}`, "nutri-1", helper.RoleNutritionist)
	if recorder.Code != http.StatusOK || targetRequested != "student-2" || gotStudent != "student-2" || targetDomain != link.DomainNutritionist {
		t.Fatalf("body student_id failed: code=%d requested=%q student=%q", recorder.Code, targetRequested, gotStudent)
	}
	recorder = doRequest(engine, http.MethodPost, "/library/meals/9/apply?student_id=student-3", "", "nutri-1", helper.RoleNutritionist)
	if recorder.Code != http.StatusOK || targetRequested != "student-3" || gotStudent != "student-3" {
		t.Fatalf("empty body apply failed: code=%d requested=%q student=%q", recorder.Code, targetRequested, gotStudent)
	}

	// Missing student_id, invalid id, invalid body.
	assertError(t, doRequest(engine, http.MethodPost, "/library/meals/9/apply", `{}`, "nutri-1", helper.RoleNutritionist), http.StatusBadRequest, "param: student_id (type: string) is required")
	assertError(t, doRequest(engine, http.MethodPost, "/library/meals/abc/apply?student_id=s", `{}`, "nutri-1", helper.RoleNutritionist), http.StatusBadRequest, "invalid id")
	assertError(t, doRequest(engine, http.MethodPost, "/library/meals/9/apply?student_id=s", `{`, "nutri-1", helper.RoleNutritionist), http.StatusBadRequest, "")

	// Denied link statuses.
	for _, status := range []int{http.StatusForbidden, http.StatusNotFound} {
		deniedStatus := status
		stubWriteTarget(t, func(caller helper.Caller, requested string, domain link.Domain) (string, *accessService.Denied) {
			return "", &accessService.Denied{Status: deniedStatus}
		})
		recorder = doRequest(engine, http.MethodPost, "/library/meals/9/apply?student_id=student-1", `{}`, "nutri-1", helper.RoleNutritionist)
		if recorder.Code != status {
			t.Fatalf("expected status %d, got %d: %s", status, recorder.Code, recorder.Body.String())
		}
	}

	// Service errors.
	stubWriteTarget(t, func(caller helper.Caller, requested string, domain link.Domain) (string, *accessService.Denied) {
		return requested, nil
	})
	fake.applyMealTemplateFn = func(context.Context, string, uint, string) (dietSchema.Meal, error) {
		return dietSchema.Meal{}, libraryService.ErrAlreadyExists
	}
	assertError(t, doRequest(engine, http.MethodPost, "/library/meals/9/apply?student_id=student-1", `{}`, "nutri-1", helper.RoleNutritionist), http.StatusBadRequest, "already exists")

	fake.applyMealTemplateFn = func(context.Context, string, uint, string) (dietSchema.Meal, error) {
		return dietSchema.Meal{}, libraryService.ErrInvalidFood
	}
	assertError(t, doRequest(engine, http.MethodPost, "/library/meals/9/apply?student_id=student-1", `{}`, "nutri-1", helper.RoleNutritionist), http.StatusBadRequest, "invalid food")

	fake.applyMealTemplateFn = func(context.Context, string, uint, string) (dietSchema.Meal, error) {
		return dietSchema.Meal{}, libraryService.ErrNotFound
	}
	assertError(t, doRequest(engine, http.MethodPost, "/library/meals/9/apply?student_id=student-1", `{}`, "nutri-1", helper.RoleNutritionist), http.StatusNotFound, "not found")
}
