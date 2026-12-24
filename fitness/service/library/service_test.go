package library

import (
	"context"
	"errors"
	"fmt"
	"strings"
	"testing"

	"health/helper"
	"health/integration/entitlements"
	dietSchema "health/schemas/diet"
	librarySchema "health/schemas/library"
	workoutSchema "health/schemas/workout"
	"health/service/plan"

	"gorm.io/gorm"
)

// fakeStore is an in-memory Store with deep copies, so tests can prove that
// templates and applied copies never share memory.
type fakeStore struct {
	nextID uint

	templates     map[uint]librarySchema.WorkoutTemplate
	mealTemplates map[uint]librarySchema.MealTemplate

	visibleExercises map[uint]bool
	visibleFoods     map[uint]bool

	workouts map[uint]workoutSchema.Workout
	meals    map[uint]dietSchema.Meal
}

func newFakeStore() *fakeStore {
	return &fakeStore{
		templates:        make(map[uint]librarySchema.WorkoutTemplate),
		mealTemplates:    make(map[uint]librarySchema.MealTemplate),
		visibleExercises: make(map[uint]bool),
		visibleFoods:     make(map[uint]bool),
		workouts:         make(map[uint]workoutSchema.Workout),
		meals:            make(map[uint]dietSchema.Meal),
	}
}

func (f *fakeStore) id() uint {
	f.nextID++
	return f.nextID
}

func cloneWorkoutExercises(exercises []librarySchema.WorkoutTemplateExercise) []librarySchema.WorkoutTemplateExercise {
	if exercises == nil {
		return nil
	}
	cloned := make([]librarySchema.WorkoutTemplateExercise, len(exercises))
	copy(cloned, exercises)
	return cloned
}

func cloneWorkoutTemplate(template librarySchema.WorkoutTemplate) librarySchema.WorkoutTemplate {
	template.Exercises = cloneWorkoutExercises(template.Exercises)
	return template
}

func cloneMealFoods(foods []librarySchema.MealTemplateFood) []librarySchema.MealTemplateFood {
	if foods == nil {
		return nil
	}
	cloned := make([]librarySchema.MealTemplateFood, len(foods))
	copy(cloned, foods)
	return cloned
}

func cloneMealTemplate(template librarySchema.MealTemplate) librarySchema.MealTemplate {
	template.Foods = cloneMealFoods(template.Foods)
	return template
}

func cloneWorkout(work workoutSchema.Workout) workoutSchema.Workout {
	if work.Exercises != nil {
		exercises := make([]workoutSchema.ExerciseWorkout, len(work.Exercises))
		copy(exercises, work.Exercises)
		work.Exercises = exercises
	}
	return work
}

func cloneMeal(meal dietSchema.Meal) dietSchema.Meal {
	if meal.Foods != nil {
		foods := make([]dietSchema.MealFood, len(meal.Foods))
		copy(foods, meal.Foods)
		meal.Foods = foods
	}
	return meal
}

func (f *fakeStore) ListWorkoutTemplates(_ context.Context, authorID string) ([]librarySchema.WorkoutTemplate, error) {
	result := make([]librarySchema.WorkoutTemplate, 0)
	for id := uint(1); id <= f.nextID; id++ {
		if template, ok := f.templates[id]; ok && template.AuthorID == authorID {
			result = append(result, cloneWorkoutTemplate(template))
		}
	}
	return result, nil
}

func (f *fakeStore) GetWorkoutTemplate(_ context.Context, authorID string, id uint) (librarySchema.WorkoutTemplate, bool, error) {
	template, ok := f.templates[id]
	if !ok || template.AuthorID != authorID {
		return librarySchema.WorkoutTemplate{}, false, nil
	}
	return cloneWorkoutTemplate(template), true, nil
}

func (f *fakeStore) CountWorkoutTemplates(_ context.Context, authorID string) (int, error) {
	count := 0
	for _, template := range f.templates {
		if template.AuthorID == authorID {
			count++
		}
	}
	return count, nil
}

func (f *fakeStore) InsertWorkoutTemplate(_ context.Context, template *librarySchema.WorkoutTemplate) error {
	template.ID = f.id()
	stored := cloneWorkoutTemplate(*template)
	for i := range stored.Exercises {
		stored.Exercises[i].ID = f.id()
		stored.Exercises[i].TemplateID = template.ID
	}
	f.templates[template.ID] = stored
	template.Exercises = cloneWorkoutExercises(stored.Exercises)
	return nil
}

func (f *fakeStore) UpdateWorkoutTemplate(_ context.Context, template *librarySchema.WorkoutTemplate) error {
	if _, ok := f.templates[template.ID]; !ok {
		return fmt.Errorf("missing template %d", template.ID)
	}
	stored := cloneWorkoutTemplate(*template)
	for i := range stored.Exercises {
		stored.Exercises[i].ID = f.id()
		stored.Exercises[i].TemplateID = template.ID
	}
	f.templates[template.ID] = stored
	template.Exercises = cloneWorkoutExercises(stored.Exercises)
	return nil
}

func (f *fakeStore) DeleteWorkoutTemplate(_ context.Context, authorID string, id uint) (librarySchema.WorkoutTemplate, bool, error) {
	template, ok := f.templates[id]
	if !ok || template.AuthorID != authorID {
		return librarySchema.WorkoutTemplate{}, false, nil
	}
	delete(f.templates, id)
	return cloneWorkoutTemplate(template), true, nil
}

func (f *fakeStore) ListMealTemplates(_ context.Context, authorID string) ([]librarySchema.MealTemplate, error) {
	result := make([]librarySchema.MealTemplate, 0)
	for id := uint(1); id <= f.nextID; id++ {
		if template, ok := f.mealTemplates[id]; ok && template.AuthorID == authorID {
			result = append(result, cloneMealTemplate(template))
		}
	}
	return result, nil
}

func (f *fakeStore) GetMealTemplate(_ context.Context, authorID string, id uint) (librarySchema.MealTemplate, bool, error) {
	template, ok := f.mealTemplates[id]
	if !ok || template.AuthorID != authorID {
		return librarySchema.MealTemplate{}, false, nil
	}
	return cloneMealTemplate(template), true, nil
}

func (f *fakeStore) CountMealTemplates(_ context.Context, authorID string) (int, error) {
	count := 0
	for _, template := range f.mealTemplates {
		if template.AuthorID == authorID {
			count++
		}
	}
	return count, nil
}

func (f *fakeStore) InsertMealTemplate(_ context.Context, template *librarySchema.MealTemplate) error {
	template.ID = f.id()
	stored := cloneMealTemplate(*template)
	for i := range stored.Foods {
		stored.Foods[i].ID = f.id()
		stored.Foods[i].TemplateID = template.ID
	}
	f.mealTemplates[template.ID] = stored
	template.Foods = cloneMealFoods(stored.Foods)
	return nil
}

func (f *fakeStore) UpdateMealTemplate(_ context.Context, template *librarySchema.MealTemplate) error {
	if _, ok := f.mealTemplates[template.ID]; !ok {
		return fmt.Errorf("missing meal template %d", template.ID)
	}
	stored := cloneMealTemplate(*template)
	for i := range stored.Foods {
		stored.Foods[i].ID = f.id()
		stored.Foods[i].TemplateID = template.ID
	}
	f.mealTemplates[template.ID] = stored
	template.Foods = cloneMealFoods(stored.Foods)
	return nil
}

func (f *fakeStore) DeleteMealTemplate(_ context.Context, authorID string, id uint) (librarySchema.MealTemplate, bool, error) {
	template, ok := f.mealTemplates[id]
	if !ok || template.AuthorID != authorID {
		return librarySchema.MealTemplate{}, false, nil
	}
	delete(f.mealTemplates, id)
	return cloneMealTemplate(template), true, nil
}

func (f *fakeStore) ExercisesVisible(_ context.Context, _ string, ids []uint) (map[uint]bool, error) {
	visible := make(map[uint]bool, len(ids))
	for _, id := range ids {
		if f.visibleExercises[id] {
			visible[id] = true
		}
	}
	return visible, nil
}

func (f *fakeStore) FoodsVisible(_ context.Context, _ string, ids []uint) (map[uint]bool, error) {
	visible := make(map[uint]bool, len(ids))
	for _, id := range ids {
		if f.visibleFoods[id] {
			visible[id] = true
		}
	}
	return visible, nil
}

func (f *fakeStore) WorkoutNameTaken(_ context.Context, studentID, name string) (bool, error) {
	for _, work := range f.workouts {
		if work.StudentID == studentID && work.Name == name {
			return true, nil
		}
	}
	return false, nil
}

func (f *fakeStore) WorkoutDayTaken(_ context.Context, studentID string, day uint) (bool, error) {
	for _, work := range f.workouts {
		if work.StudentID == studentID && work.DayOfWeek == day {
			return true, nil
		}
	}
	return false, nil
}

func (f *fakeStore) InsertWorkout(_ context.Context, work *workoutSchema.Workout) error {
	work.ID = f.id()
	stored := cloneWorkout(*work)
	for i := range stored.Exercises {
		stored.Exercises[i].ID = f.id()
		stored.Exercises[i].WorkoutID = work.ID
	}
	f.workouts[work.ID] = stored
	work.Exercises = nil
	if stored.Exercises != nil {
		work.Exercises = make([]workoutSchema.ExerciseWorkout, len(stored.Exercises))
		copy(work.Exercises, stored.Exercises)
	}
	return nil
}

func (f *fakeStore) WorkoutForStudent(_ context.Context, studentID string, workoutID uint) (workoutSchema.Workout, bool, error) {
	work, ok := f.workouts[workoutID]
	if !ok || work.StudentID != studentID {
		return workoutSchema.Workout{}, false, nil
	}
	return cloneWorkout(work), true, nil
}

func (f *fakeStore) MealNameTaken(_ context.Context, studentID, name string) (bool, error) {
	for _, meal := range f.meals {
		if meal.StudentID == studentID && meal.Name == name {
			return true, nil
		}
	}
	return false, nil
}

func (f *fakeStore) InsertMeal(_ context.Context, meal *dietSchema.Meal) error {
	meal.ID = f.id()
	stored := cloneMeal(*meal)
	for i := range stored.Foods {
		stored.Foods[i].ID = f.id()
		stored.Foods[i].MealID = meal.ID
	}
	f.meals[meal.ID] = stored
	meal.Foods = nil
	if stored.Foods != nil {
		meal.Foods = make([]dietSchema.MealFood, len(stored.Foods))
		copy(meal.Foods, stored.Foods)
	}
	return nil
}

// seedWorkoutTemplate stores a template directly, bypassing validation/gates,
// to test edge cases like out-of-order positions.
func (f *fakeStore) seedWorkoutTemplate(template librarySchema.WorkoutTemplate) librarySchema.WorkoutTemplate {
	template.ID = f.id()
	for i := range template.Exercises {
		template.Exercises[i].ID = f.id()
		template.Exercises[i].TemplateID = template.ID
	}
	stored := cloneWorkoutTemplate(template)
	f.templates[stored.ID] = stored
	return cloneWorkoutTemplate(stored)
}

func uintPtr(value uint) *uint {
	return &value
}

func stubFreePlan(t *testing.T) {
	t.Helper()
	restore := plan.SetPlanProviderForTests(func(string) entitlements.FitnessPlan {
		return entitlements.FreeFitnessPlan()
	})
	t.Cleanup(restore)
}

func stubPayPlan(t *testing.T) {
	t.Helper()
	restore := plan.SetPlanProviderForTests(func(string) entitlements.FitnessPlan {
		return entitlements.FitnessPlan{Plan: entitlements.PlanPay, UnlimitedStudents: true, UnlimitedLibrary: true}
	})
	t.Cleanup(restore)
}

func requireLimitExceeded(t *testing.T, err error, feature string, limit, current int) {
	t.Helper()
	var exceeded *plan.LimitExceeded
	if !errors.As(err, &exceeded) {
		t.Fatalf("expected *plan.LimitExceeded, got %v", err)
	}
	if exceeded.Feature != feature || exceeded.Limit != limit || exceeded.Current != current {
		t.Fatalf("unexpected limit exceeded: %+v", exceeded)
	}
}

func workoutExercise(id uint, position int) librarySchema.WorkoutTemplateExercise {
	return librarySchema.WorkoutTemplateExercise{
		ExerciseID:       id,
		Series:           4,
		Load:             42.5,
		RestSeconds:      90,
		Repetitions:      10,
		DurationSeconds:  0,
		Notes:            "nota",
		Position:         position,
		Technique:        workoutSchema.TechniqueDropSet,
		TechniqueSets:    3,
		DropPercent:      20,
		RestPauseSeconds: 15,
		RestPauseReps:    5,
		TechniqueGroup:   7,
		Model:            gorm.Model{ID: 999},
	}
}

func mealFood(id uint, position int) librarySchema.MealTemplateFood {
	return librarySchema.MealTemplateFood{
		FoodID:      id,
		Quantity:    100,
		Observation: "cozido",
		Position:    position,
		Model:       gorm.Model{ID: 888},
	}
}

func TestWorkoutTemplateCRUD(t *testing.T) {
	store := newFakeStore()
	store.visibleExercises[1] = true
	store.visibleExercises[2] = true
	service := NewService(store)
	ctx := context.Background()

	created, err := service.CreateWorkoutTemplate(ctx, "pro-1", false, WorkoutTemplateInput{
		Name:      "  Treino A  ",
		DayOfWeek: 2,
		Exercises: []librarySchema.WorkoutTemplateExercise{workoutExercise(1, 0), workoutExercise(2, 0)},
	})
	if err != nil {
		t.Fatalf("create failed: %v", err)
	}
	if created.ID == 0 || created.Name != "Treino A" || created.AuthorID != "pro-1" || created.DayOfWeek != 2 {
		t.Fatalf("unexpected template: %+v", created)
	}
	if len(created.Exercises) != 2 || created.Exercises[0].Position != 1 || created.Exercises[1].Position != 2 {
		t.Fatalf("positions should be normalized 1..n: %+v", created.Exercises)
	}
	if created.Exercises[0].ID == 999 || created.Exercises[0].TemplateID != created.ID {
		t.Fatalf("child model/template id must be reset: %+v", created.Exercises[0])
	}

	list, err := service.ListWorkoutTemplates(ctx, "pro-1")
	if err != nil || len(list) != 1 {
		t.Fatalf("list failed: len=%d err=%v", len(list), err)
	}
	if other, _ := service.ListWorkoutTemplates(ctx, "pro-2"); len(other) != 0 {
		t.Fatalf("other professional should see nothing, got %d", len(other))
	}

	got, err := service.GetWorkoutTemplate(ctx, "pro-1", created.ID)
	if err != nil || got.Name != "Treino A" {
		t.Fatalf("get failed: %+v err=%v", got, err)
	}
	if _, err := service.GetWorkoutTemplate(ctx, "pro-2", created.ID); !errors.Is(err, ErrNotFound) {
		t.Fatalf("other professional must get ErrNotFound, got %v", err)
	}

	updated, err := service.UpdateWorkoutTemplate(ctx, "pro-1", created.ID, WorkoutTemplateInput{
		Name:      "Treino B",
		DayOfWeek: 4,
		Exercises: []librarySchema.WorkoutTemplateExercise{workoutExercise(2, 0)},
	})
	if err != nil {
		t.Fatalf("update failed: %v", err)
	}
	if updated.Name != "Treino B" || updated.DayOfWeek != 4 || len(updated.Exercises) != 1 || updated.Exercises[0].ExerciseID != 2 {
		t.Fatalf("unexpected updated template: %+v", updated)
	}
	if _, err := service.UpdateWorkoutTemplate(ctx, "pro-2", created.ID, WorkoutTemplateInput{Name: "x", Exercises: []librarySchema.WorkoutTemplateExercise{workoutExercise(1, 0)}}); !errors.Is(err, ErrNotFound) {
		t.Fatalf("other professional update must be ErrNotFound, got %v", err)
	}

	deleted, err := service.DeleteWorkoutTemplate(ctx, "pro-1", created.ID)
	if err != nil || deleted.ID != created.ID {
		t.Fatalf("delete failed: %+v err=%v", deleted, err)
	}
	if _, err := service.GetWorkoutTemplate(ctx, "pro-1", created.ID); !errors.Is(err, ErrNotFound) {
		t.Fatalf("deleted template must be ErrNotFound, got %v", err)
	}
	if _, err := service.DeleteWorkoutTemplate(ctx, "pro-1", created.ID); !errors.Is(err, ErrNotFound) {
		t.Fatalf("deleting twice must be ErrNotFound, got %v", err)
	}
	if _, err := service.DeleteWorkoutTemplate(ctx, "pro-2", created.ID); !errors.Is(err, ErrNotFound) {
		t.Fatalf("other professional delete must be ErrNotFound, got %v", err)
	}
}

func TestWorkoutTemplateValidation(t *testing.T) {
	store := newFakeStore()
	store.visibleExercises[1] = true
	service := NewService(store)
	ctx := context.Background()
	stubFreePlan(t)

	validExercises := []librarySchema.WorkoutTemplateExercise{workoutExercise(1, 0)}
	cases := []struct {
		name  string
		input WorkoutTemplateInput
		want  error
	}{
		{name: "empty name", input: WorkoutTemplateInput{Name: "   ", Exercises: validExercises}, want: ErrInvalidInput},
		{name: "name too long", input: WorkoutTemplateInput{Name: strings.Repeat("a", 121), Exercises: validExercises}, want: ErrInvalidInput},
		{name: "day above 7", input: WorkoutTemplateInput{Name: "ok", DayOfWeek: 8, Exercises: validExercises}, want: ErrInvalidInput},
		{name: "no exercises", input: WorkoutTemplateInput{Name: "ok"}, want: ErrInvalidInput},
		{name: "invisible exercise", input: WorkoutTemplateInput{Name: "ok", Exercises: []librarySchema.WorkoutTemplateExercise{workoutExercise(99, 0)}}, want: ErrInvalidExercise},
	}
	for _, tc := range cases {
		if _, err := service.CreateWorkoutTemplate(ctx, "pro-1", false, tc.input); !errors.Is(err, tc.want) {
			t.Fatalf("%s: expected %v, got %v", tc.name, tc.want, err)
		}
	}
	if count, _ := store.CountWorkoutTemplates(ctx, "pro-1"); count != 0 {
		t.Fatalf("no template should be stored on validation errors, got %d", count)
	}

	// Boundary values are accepted.
	if _, err := service.CreateWorkoutTemplate(ctx, "pro-1", false, WorkoutTemplateInput{
		Name:      strings.Repeat("a", 120),
		DayOfWeek: 7,
		Exercises: validExercises,
	}); err != nil {
		t.Fatalf("120-char name and day 7 should be valid: %v", err)
	}

	created, err := service.CreateWorkoutTemplate(ctx, "pro-1", false, WorkoutTemplateInput{Name: "Original", Exercises: validExercises})
	if err != nil {
		t.Fatalf("create failed: %v", err)
	}
	if _, err := service.UpdateWorkoutTemplate(ctx, "pro-1", created.ID, WorkoutTemplateInput{Name: " ", Exercises: validExercises}); !errors.Is(err, ErrInvalidInput) {
		t.Fatalf("update with empty name must fail, got %v", err)
	}
	if _, err := service.UpdateWorkoutTemplate(ctx, "pro-1", created.ID, WorkoutTemplateInput{Name: "ok", DayOfWeek: 9, Exercises: validExercises}); !errors.Is(err, ErrInvalidInput) {
		t.Fatalf("update with day > 7 must fail, got %v", err)
	}
	if _, err := service.UpdateWorkoutTemplate(ctx, "pro-1", created.ID, WorkoutTemplateInput{Name: "ok"}); !errors.Is(err, ErrInvalidInput) {
		t.Fatalf("update without exercises must fail, got %v", err)
	}
	if _, err := service.UpdateWorkoutTemplate(ctx, "pro-1", created.ID, WorkoutTemplateInput{Name: "ok", Exercises: []librarySchema.WorkoutTemplateExercise{workoutExercise(99, 0)}}); !errors.Is(err, ErrInvalidExercise) {
		t.Fatalf("update with invisible exercise must fail, got %v", err)
	}
}

func TestWorkoutTemplateFreeLimitGate(t *testing.T) {
	store := newFakeStore()
	store.visibleExercises[1] = true
	service := NewService(store)
	ctx := context.Background()
	stubFreePlan(t)

	var templates []librarySchema.WorkoutTemplate
	for i := 0; i < entitlements.FreeWorkoutTemplatesLimit; i++ {
		template, err := service.CreateWorkoutTemplate(ctx, "pro-1", false, WorkoutTemplateInput{
			Name:      fmt.Sprintf("Modelo %d", i),
			Exercises: []librarySchema.WorkoutTemplateExercise{workoutExercise(1, 0)},
		})
		if err != nil {
			t.Fatalf("template %d should be allowed: %v", i, err)
		}
		templates = append(templates, template)
	}

	_, err := service.CreateWorkoutTemplate(ctx, "pro-1", false, WorkoutTemplateInput{
		Name:      "Modelo extra",
		Exercises: []librarySchema.WorkoutTemplateExercise{workoutExercise(1, 0)},
	})
	requireLimitExceeded(t, err, helper.PlanFeatureWorkoutTemplates, entitlements.FreeWorkoutTemplatesLimit, entitlements.FreeWorkoutTemplatesLimit)
	if !strings.Contains(err.Error(), "modelos de treino") {
		t.Fatalf("unexpected message: %v", err)
	}

	// Editing and deleting an existing template is never blocked by the gate.
	if _, err := service.UpdateWorkoutTemplate(ctx, "pro-1", templates[0].ID, WorkoutTemplateInput{
		Name:      "Editado",
		Exercises: []librarySchema.WorkoutTemplateExercise{workoutExercise(1, 0)},
	}); err != nil {
		t.Fatalf("update at limit must be allowed: %v", err)
	}
	if _, err := service.DeleteWorkoutTemplate(ctx, "pro-1", templates[0].ID); err != nil {
		t.Fatalf("delete at limit must be allowed: %v", err)
	}

	// Freed slot allows creating again.
	if _, err := service.CreateWorkoutTemplate(ctx, "pro-1", false, WorkoutTemplateInput{
		Name:      "Depois de apagar",
		Exercises: []librarySchema.WorkoutTemplateExercise{workoutExercise(1, 0)},
	}); err != nil {
		t.Fatalf("create after freeing a slot should be allowed: %v", err)
	}

	// Another professional has their own free quota.
	if _, err := service.CreateWorkoutTemplate(ctx, "pro-2", false, WorkoutTemplateInput{
		Name:      "Outro pro",
		Exercises: []librarySchema.WorkoutTemplateExercise{workoutExercise(1, 0)},
	}); err != nil {
		t.Fatalf("other professional quota must be independent: %v", err)
	}
}

func TestWorkoutTemplatePaidAndAdminUnlimited(t *testing.T) {
	store := newFakeStore()
	store.visibleExercises[1] = true
	service := NewService(store)
	ctx := context.Background()
	stubPayPlan(t)

	for i := 0; i < entitlements.FreeWorkoutTemplatesLimit+3; i++ {
		if _, err := service.CreateWorkoutTemplate(ctx, "pro-pay", false, WorkoutTemplateInput{
			Name:      fmt.Sprintf("Pago %d", i),
			Exercises: []librarySchema.WorkoutTemplateExercise{workoutExercise(1, 0)},
		}); err != nil {
			t.Fatalf("paid template %d should be allowed: %v", i, err)
		}
	}

	// ADMIN bypasses the gate even with the free plan provider.
	stubFreePlan(t)
	for i := 0; i < entitlements.FreeWorkoutTemplatesLimit+3; i++ {
		if _, err := service.CreateWorkoutTemplate(ctx, "admin-1", true, WorkoutTemplateInput{
			Name:      fmt.Sprintf("Admin %d", i),
			Exercises: []librarySchema.WorkoutTemplateExercise{workoutExercise(1, 0)},
		}); err != nil {
			t.Fatalf("ADMIN template %d should be allowed: %v", i, err)
		}
	}
}

func TestApplyWorkoutTemplateCopiesSnapshot(t *testing.T) {
	store := newFakeStore()
	store.visibleExercises[1] = true
	store.visibleExercises[2] = true
	service := NewService(store)
	ctx := context.Background()
	stubFreePlan(t)

	first := workoutExercise(1, 1)
	second := workoutExercise(2, 2)
	template, err := service.CreateWorkoutTemplate(ctx, "pro-1", false, WorkoutTemplateInput{
		Name:      "Hipertrofia",
		DayOfWeek: 3,
		Exercises: []librarySchema.WorkoutTemplateExercise{first, second},
	})
	if err != nil {
		t.Fatalf("create failed: %v", err)
	}

	work, err := service.ApplyWorkoutTemplate(ctx, "pro-1", template.ID, "student-1", "", nil)
	if err != nil {
		t.Fatalf("apply failed: %v", err)
	}
	if work.ID == 0 || work.Name != "Hipertrofia" || work.DayOfWeek != 3 || work.StudentID != "student-1" || work.AuthorID != "pro-1" {
		t.Fatalf("unexpected workout header: %+v", work)
	}
	if len(work.Exercises) != 2 {
		t.Fatalf("expected 2 exercises, got %d", len(work.Exercises))
	}
	for i, exercise := range work.Exercises {
		if exercise.ExerciseID != template.Exercises[i].ExerciseID || exercise.Series != 4 || exercise.Load != 42.5 ||
			exercise.RestSeconds != 90 || exercise.Repetitions != 10 || exercise.Notes != "nota" ||
			exercise.Position != i+1 || exercise.Technique != workoutSchema.TechniqueDropSet ||
			exercise.TechniqueSets != 3 || exercise.DropPercent != 20 || exercise.RestPauseSeconds != 15 ||
			exercise.RestPauseReps != 5 || exercise.TechniqueGroup != 7 || exercise.WorkoutID != work.ID {
			t.Fatalf("exercise %d not copied correctly: %+v", i, exercise)
		}
	}

	// Name/day overrides are honored.
	overridden, err := service.ApplyWorkoutTemplate(ctx, "pro-1", template.ID, "student-1", "  Nome custom  ", uintPtr(5))
	if err != nil {
		t.Fatalf("apply with overrides failed: %v", err)
	}
	if overridden.Name != "Nome custom" || overridden.DayOfWeek != 5 {
		t.Fatalf("overrides not applied: %+v", overridden)
	}

	// Day override 0 skips day conflict and uses day 0.
	zero := uint(0)
	noDay, err := service.ApplyWorkoutTemplate(ctx, "pro-1", template.ID, "student-1", "Sem dia", &zero)
	if err != nil {
		t.Fatalf("apply day 0 failed: %v", err)
	}
	if noDay.DayOfWeek != 0 {
		t.Fatalf("expected day 0, got %d", noDay.DayOfWeek)
	}
	// Another day with day 0 can be created (no conflict for day 0).
	if _, err := service.ApplyWorkoutTemplate(ctx, "pro-1", template.ID, "student-1", "Sem dia 2", &zero); err != nil {
		t.Fatalf("day 0 should not conflict: %v", err)
	}

	// Snapshot independence: editing the template does not touch the copy.
	if _, err := service.UpdateWorkoutTemplate(ctx, "pro-1", template.ID, WorkoutTemplateInput{
		Name:      "Outro nome",
		DayOfWeek: 6,
		Exercises: []librarySchema.WorkoutTemplateExercise{workoutExercise(2, 0)},
	}); err != nil {
		t.Fatalf("template update failed: %v", err)
	}
	stored := store.workouts[work.ID]
	if stored.Name != "Hipertrofia" || stored.DayOfWeek != 3 || len(stored.Exercises) != 2 || stored.Exercises[0].ExerciseID != 1 {
		t.Fatalf("editing template changed the applied workout: %+v", stored)
	}

	// Deleting the template does not touch the copies.
	if _, err := service.DeleteWorkoutTemplate(ctx, "pro-1", template.ID); err != nil {
		t.Fatalf("template delete failed: %v", err)
	}
	if _, ok := store.workouts[work.ID]; !ok {
		t.Fatal("deleting template removed the applied workout")
	}
	// Editing the applied workout does not touch other copies.
	stored = store.workouts[overridden.ID]
	stored.Name = "Alterado no aluno"
	store.workouts[overridden.ID] = stored
	other := store.workouts[work.ID]
	if other.Name != "Hipertrofia" {
		t.Fatalf("editing one workout changed another: %+v", other)
	}
}

func TestApplyWorkoutTemplateOrderingAndConflicts(t *testing.T) {
	store := newFakeStore()
	store.visibleExercises[1] = true
	store.visibleExercises[2] = true
	service := NewService(store)
	ctx := context.Background()
	stubFreePlan(t)

	// Seed a template with out-of-order positions and a legacy position 0.
	template := store.seedWorkoutTemplate(librarySchema.WorkoutTemplate{
		Name:      "Ordenado",
		AuthorID:  "pro-1",
		DayOfWeek: 2,
		Exercises: []librarySchema.WorkoutTemplateExercise{
			{ExerciseID: 2, Position: 10},
			{ExerciseID: 1, Position: 0},
			{ExerciseID: 1, Position: 5, Series: 3},
		},
	})

	work, err := service.ApplyWorkoutTemplate(ctx, "pro-1", template.ID, "student-1", "", nil)
	if err != nil {
		t.Fatalf("apply failed: %v", err)
	}
	if len(work.Exercises) != 3 {
		t.Fatalf("expected 3 exercises, got %d", len(work.Exercises))
	}
	// position 0 falls back to loop index (sorted by position then ID): 0 (idx 0 -> 1), 5, 10.
	if work.Exercises[0].ExerciseID != 1 || work.Exercises[0].Position != 1 {
		t.Fatalf("legacy position 0 should sort first with fallback position 1: %+v", work.Exercises[0])
	}
	if work.Exercises[1].ExerciseID != 1 || work.Exercises[1].Position != 5 || work.Exercises[1].Series != 3 {
		t.Fatalf("position 5 should come second: %+v", work.Exercises[1])
	}
	if work.Exercises[2].ExerciseID != 2 || work.Exercises[2].Position != 10 {
		t.Fatalf("position 10 should come last: %+v", work.Exercises[2])
	}

	// Name conflict.
	if _, err := service.ApplyWorkoutTemplate(ctx, "pro-1", template.ID, "student-1", "", nil); !errors.Is(err, ErrAlreadyExists) {
		t.Fatalf("duplicated name must be ErrAlreadyExists, got %v", err)
	}
	// Day conflict with a different name.
	if _, err := service.ApplyWorkoutTemplate(ctx, "pro-1", template.ID, "student-1", "Outro nome", nil); !errors.Is(err, ErrDayConflict) {
		t.Fatalf("duplicated day must be ErrDayConflict, got %v", err)
	}
	// Invalidd override day.
	if _, err := service.ApplyWorkoutTemplate(ctx, "pro-1", template.ID, "student-1", "Outro nome", uintPtr(8)); !errors.Is(err, ErrInvalidInput) {
		t.Fatalf("day > 7 must be ErrInvalidInput, got %v", err)
	}
	// Other professional cannot apply (strict ownership).
	if _, err := service.ApplyWorkoutTemplate(ctx, "pro-2", template.ID, "student-1", "Nome livre", uintPtr(4)); !errors.Is(err, ErrNotFound) {
		t.Fatalf("other professional apply must be ErrNotFound, got %v", err)
	}
	// Missing template.
	if _, err := service.ApplyWorkoutTemplate(ctx, "pro-1", 9999, "student-1", "Nome livre", uintPtr(4)); !errors.Is(err, ErrNotFound) {
		t.Fatalf("missing template must be ErrNotFound, got %v", err)
	}
}

func TestApplyWorkoutTemplateDefaultDayKeepsConflictCheck(t *testing.T) {
	store := newFakeStore()
	store.visibleExercises[1] = true
	service := NewService(store)
	ctx := context.Background()
	stubFreePlan(t)

	template, err := service.CreateWorkoutTemplate(ctx, "pro-1", false, WorkoutTemplateInput{
		Name:      "Dia 4",
		DayOfWeek: 4,
		Exercises: []librarySchema.WorkoutTemplateExercise{workoutExercise(1, 0)},
	})
	if err != nil {
		t.Fatalf("create failed: %v", err)
	}
	if _, err := service.ApplyWorkoutTemplate(ctx, "pro-1", template.ID, "student-1", "", nil); err != nil {
		t.Fatalf("first apply failed: %v", err)
	}
	if _, err := service.ApplyWorkoutTemplate(ctx, "pro-1", template.ID, "student-1", "Novo nome", nil); !errors.Is(err, ErrDayConflict) {
		t.Fatalf("default template day must conflict, got %v", err)
	}
}

func TestApplyWorkoutTemplateNotBlockedByLibraryLimit(t *testing.T) {
	store := newFakeStore()
	store.visibleExercises[1] = true
	service := NewService(store)
	ctx := context.Background()
	stubFreePlan(t)

	var first librarySchema.WorkoutTemplate
	for i := 0; i < entitlements.FreeWorkoutTemplatesLimit; i++ {
		created, err := service.CreateWorkoutTemplate(ctx, "pro-1", false, WorkoutTemplateInput{
			Name:      fmt.Sprintf("Modelo %d", i),
			Exercises: []librarySchema.WorkoutTemplateExercise{workoutExercise(1, 0)},
		})
		if err != nil {
			t.Fatalf("create %d failed: %v", i, err)
		}
		if i == 0 {
			first = created
		}
	}
	// At the library limit, applying is still allowed because applying does not
	// create a template.
	if _, err := service.ApplyWorkoutTemplate(ctx, "pro-1", first.ID, "student-1", "", nil); err != nil {
		t.Fatalf("apply at library limit must be allowed: %v", err)
	}
}

func TestSaveWorkoutAsTemplateSnapshotAndGate(t *testing.T) {
	store := newFakeStore()
	store.visibleExercises[1] = true
	store.visibleExercises[2] = true
	service := NewService(store)
	ctx := context.Background()
	stubFreePlan(t)

	// Seed a student workout owned by a professional.
	source := workoutSchema.Workout{
		Name:      "Treino do aluno",
		StudentID: "student-1",
		AuthorID:  "pro-1",
		DayOfWeek: 2,
		Exercises: []workoutSchema.ExerciseWorkout{
			{ExerciseID: 2, Series: 3, Load: 20, RestSeconds: 60, Repetitions: 12, Notes: "n2", Position: 2, Technique: workoutSchema.TechniqueRestPause, TechniqueSets: 2, RestPauseSeconds: 15, RestPauseReps: 5},
			{ExerciseID: 1, Series: 4, Load: 30, RestSeconds: 90, Repetitions: 8, Notes: "n1", Position: 1},
		},
	}
	if err := store.InsertWorkout(ctx, &source); err != nil {
		t.Fatalf("seed workout failed: %v", err)
	}

	template, err := service.SaveWorkoutAsTemplate(ctx, "pro-1", false, "student-1", source.ID, "")
	if err != nil {
		t.Fatalf("from-workout failed: %v", err)
	}
	if template.Name != "Treino do aluno" || template.DayOfWeek != 2 || template.AuthorID != "pro-1" {
		t.Fatalf("unexpected template header: %+v", template)
	}
	if len(template.Exercises) != 2 {
		t.Fatalf("expected 2 exercises, got %d", len(template.Exercises))
	}
	if template.Exercises[0].ExerciseID != 1 || template.Exercises[0].Position != 1 || template.Exercises[0].Series != 4 {
		t.Fatalf("exercises should be sorted by position: %+v", template.Exercises)
	}
	if template.Exercises[1].ExerciseID != 2 || template.Exercises[1].Technique != workoutSchema.TechniqueRestPause ||
		template.Exercises[1].RestPauseSeconds != 15 || template.Exercises[1].RestPauseReps != 5 || template.Exercises[1].Notes != "n2" {
		t.Fatalf("technique fields not copied: %+v", template.Exercises[1])
	}

	// Name override.
	renamed, err := service.SaveWorkoutAsTemplate(ctx, "pro-1", false, "student-1", source.ID, "  Modelo custom  ")
	if err != nil || renamed.Name != "Modelo custom" {
		t.Fatalf("name override failed: %+v err=%v", renamed, err)
	}

	// Editing the source workout does not change the template (snapshot).
	updatedSource := store.workouts[source.ID]
	updatedSource.Name = "Nome alterado"
	updatedSource.Exercises[0].Series = 99
	store.workouts[source.ID] = updatedSource
	stored := store.templates[template.ID]
	if stored.Name != "Treino do aluno" || stored.Exercises[0].Series != 4 {
		t.Fatalf("editing source workout changed the template: %+v", stored)
	}

	// Source workout from another student or missing is not found.
	if _, err := service.SaveWorkoutAsTemplate(ctx, "pro-1", false, "student-2", source.ID, "x"); !errors.Is(err, ErrNotFound) {
		t.Fatalf("workout of another student must be ErrNotFound, got %v", err)
	}
	if _, err := service.SaveWorkoutAsTemplate(ctx, "pro-1", false, "student-1", 9999, "x"); !errors.Is(err, ErrNotFound) {
		t.Fatalf("missing workout must be ErrNotFound, got %v", err)
	}
	if _, err := service.SaveWorkoutAsTemplate(ctx, "pro-1", false, "student-1", 0, "x"); !errors.Is(err, ErrInvalidInput) {
		t.Fatalf("workout id 0 must be ErrInvalidInput, got %v", err)
	}

	// From-workout shares the free template limit gate. There are already 2
	// templates for pro-1; fill up to the limit then expect 402.
	for i := 2; i < entitlements.FreeWorkoutTemplatesLimit; i++ {
		if _, err := service.CreateWorkoutTemplate(ctx, "pro-1", false, WorkoutTemplateInput{
			Name:      fmt.Sprintf("Extra %d", i),
			Exercises: []librarySchema.WorkoutTemplateExercise{workoutExercise(1, 0)},
		}); err != nil {
			t.Fatalf("fill template %d failed: %v", i, err)
		}
	}
	_, err = service.SaveWorkoutAsTemplate(ctx, "pro-1", false, "student-1", source.ID, "Excede")
	requireLimitExceeded(t, err, helper.PlanFeatureWorkoutTemplates, entitlements.FreeWorkoutTemplatesLimit, entitlements.FreeWorkoutTemplatesLimit)

	// ADMIN bypasses.
	if _, err := service.SaveWorkoutAsTemplate(ctx, "admin-1", true, "student-1", source.ID, "Admin from workout"); err != nil {
		t.Fatalf("ADMIN should bypass from-workout gate: %v", err)
	}
}

func TestMealTemplateCRUDValidationAndLimit(t *testing.T) {
	store := newFakeStore()
	store.visibleFoods[1] = true
	store.visibleFoods[2] = true
	service := NewService(store)
	ctx := context.Background()
	stubFreePlan(t)

	created, err := service.CreateMealTemplate(ctx, "nutri-1", false, MealTemplateInput{
		Name:  "  Café  ",
		Hour:  " 08:00 ",
		Foods: []librarySchema.MealTemplateFood{mealFood(1, 0), mealFood(2, 0)},
	})
	if err != nil {
		t.Fatalf("create failed: %v", err)
	}
	if created.Name != "Café" || created.Hour != "08:00" || created.AuthorID != "nutri-1" {
		t.Fatalf("unexpected template: %+v", created)
	}
	if len(created.Foods) != 2 || created.Foods[0].Position != 1 || created.Foods[1].Position != 2 || created.Foods[0].ID == 888 || created.Foods[0].TemplateID != created.ID {
		t.Fatalf("foods should be normalized: %+v", created.Foods)
	}

	if _, err := service.GetMealTemplate(ctx, "nutri-2", created.ID); !errors.Is(err, ErrNotFound) {
		t.Fatalf("other nutritionist must get ErrNotFound, got %v", err)
	}
	if other, _ := service.ListMealTemplates(ctx, "nutri-2"); len(other) != 0 {
		t.Fatalf("other nutritionist should see nothing, got %d", len(other))
	}
	if _, err := service.UpdateMealTemplate(ctx, "nutri-2", created.ID, MealTemplateInput{Name: "x", Hour: "1", Foods: []librarySchema.MealTemplateFood{mealFood(1, 0)}}); !errors.Is(err, ErrNotFound) {
		t.Fatalf("other nutritionist update must be ErrNotFound, got %v", err)
	}

	validFoods := []librarySchema.MealTemplateFood{mealFood(1, 0)}
	cases := []struct {
		name  string
		input MealTemplateInput
		want  error
	}{
		{name: "empty name", input: MealTemplateInput{Name: " ", Hour: "08:00", Foods: validFoods}, want: ErrInvalidInput},
		{name: "name too long", input: MealTemplateInput{Name: strings.Repeat("a", 121), Hour: "08:00", Foods: validFoods}, want: ErrInvalidInput},
		{name: "empty hour", input: MealTemplateInput{Name: "ok", Hour: "  ", Foods: validFoods}, want: ErrInvalidInput},
		{name: "no foods", input: MealTemplateInput{Name: "ok", Hour: "08:00"}, want: ErrInvalidInput},
		{name: "invisible food", input: MealTemplateInput{Name: "ok", Hour: "08:00", Foods: []librarySchema.MealTemplateFood{mealFood(99, 0)}}, want: ErrInvalidFood},
	}
	for _, tc := range cases {
		if _, err := service.CreateMealTemplate(ctx, "nutri-1", false, tc.input); !errors.Is(err, tc.want) {
			t.Fatalf("%s: expected %v, got %v", tc.name, tc.want, err)
		}
	}

	updated, err := service.UpdateMealTemplate(ctx, "nutri-1", created.ID, MealTemplateInput{
		Name:  "Almoço",
		Hour:  "12:30",
		Foods: []librarySchema.MealTemplateFood{mealFood(2, 0)},
	})
	if err != nil || updated.Name != "Almoço" || updated.Hour != "12:30" || len(updated.Foods) != 1 || updated.Foods[0].FoodID != 2 {
		t.Fatalf("update failed: %+v err=%v", updated, err)
	}

	// Fill the remaining free slots and assert gate on the 6th.
	for i := 1; i < entitlements.FreeMealTemplatesLimit; i++ {
		if _, err := service.CreateMealTemplate(ctx, "nutri-1", false, MealTemplateInput{
			Name:  fmt.Sprintf("Refeição %d", i),
			Hour:  "10:00",
			Foods: validFoods,
		}); err != nil {
			t.Fatalf("meal template %d should be allowed: %v", i, err)
		}
	}
	_, err = service.CreateMealTemplate(ctx, "nutri-1", false, MealTemplateInput{
		Name:  "Excede",
		Hour:  "10:00",
		Foods: validFoods,
	})
	requireLimitExceeded(t, err, helper.PlanFeatureMealTemplates, entitlements.FreeMealTemplatesLimit, entitlements.FreeMealTemplatesLimit)

	// Update/delete are never blocked by the gate.
	if _, err := service.UpdateMealTemplate(ctx, "nutri-1", created.ID, MealTemplateInput{Name: "Editado", Hour: "12:00", Foods: validFoods}); err != nil {
		t.Fatalf("update at limit must be allowed: %v", err)
	}
	if _, err := service.DeleteMealTemplate(ctx, "nutri-1", created.ID); err != nil {
		t.Fatalf("delete at limit must be allowed: %v", err)
	}
	if _, err := service.DeleteMealTemplate(ctx, "nutri-1", created.ID); !errors.Is(err, ErrNotFound) {
		t.Fatalf("deleting twice must be ErrNotFound, got %v", err)
	}

	// Paid plan is unlimited.
	stubPayPlan(t)
	for i := 0; i < entitlements.FreeMealTemplatesLimit+3; i++ {
		if _, err := service.CreateMealTemplate(ctx, "nutri-pay", false, MealTemplateInput{
			Name:  fmt.Sprintf("Pago %d", i),
			Hour:  "10:00",
			Foods: validFoods,
		}); err != nil {
			t.Fatalf("paid meal template %d should be allowed: %v", i, err)
		}
	}

	// ADMIN bypasses even on the free plan.
	stubFreePlan(t)
	for i := 0; i < entitlements.FreeMealTemplatesLimit+3; i++ {
		if _, err := service.CreateMealTemplate(ctx, "admin-1", true, MealTemplateInput{
			Name:  fmt.Sprintf("Admin %d", i),
			Hour:  "10:00",
			Foods: validFoods,
		}); err != nil {
			t.Fatalf("ADMIN meal template %d should be allowed: %v", i, err)
		}
	}
}

func TestApplyMealTemplateCopiesSnapshot(t *testing.T) {
	store := newFakeStore()
	store.visibleFoods[1] = true
	store.visibleFoods[2] = true
	service := NewService(store)
	ctx := context.Background()
	stubFreePlan(t)

	template, err := service.CreateMealTemplate(ctx, "nutri-1", false, MealTemplateInput{
		Name:  "Café da manhã",
		Hour:  "07:30",
		Foods: []librarySchema.MealTemplateFood{mealFood(1, 0), mealFood(2, 0)},
	})
	if err != nil {
		t.Fatalf("create failed: %v", err)
	}

	meal, err := service.ApplyMealTemplate(ctx, "nutri-1", template.ID, "student-1")
	if err != nil {
		t.Fatalf("apply failed: %v", err)
	}
	if meal.ID == 0 || meal.Name != "Café da manhã" || meal.Hour != "07:30" || meal.StudentID != "student-1" || meal.AuthorID != "nutri-1" {
		t.Fatalf("unexpected meal header: %+v", meal)
	}
	if len(meal.Foods) != 2 {
		t.Fatalf("expected 2 foods, got %d", len(meal.Foods))
	}
	if meal.Foods[0].MealFood != 1 || meal.Foods[0].Quantity != 100 || meal.Foods[0].Observation != "cozido" || meal.Foods[0].MealID != meal.ID {
		t.Fatalf("food 0 not copied: %+v", meal.Foods[0])
	}
	if meal.Foods[1].MealFood != 2 || meal.Foods[1].MealID != meal.ID {
		t.Fatalf("food 1 not copied: %+v", meal.Foods[1])
	}

	// Snapshot independence: editing the template does not touch the meal.
	if _, err := service.UpdateMealTemplate(ctx, "nutri-1", template.ID, MealTemplateInput{
		Name:  "Outro nome",
		Hour:  "09:00",
		Foods: []librarySchema.MealTemplateFood{mealFood(2, 0)},
	}); err != nil {
		t.Fatalf("template update failed: %v", err)
	}
	stored := store.meals[meal.ID]
	if stored.Name != "Café da manhã" || stored.Hour != "07:30" || len(stored.Foods) != 2 || stored.Foods[0].MealFood != 1 {
		t.Fatalf("editing template changed the meal: %+v", stored)
	}
	// Deleting the template does not touch the meal.
	if _, err := service.DeleteMealTemplate(ctx, "nutri-1", template.ID); err != nil {
		t.Fatalf("template delete failed: %v", err)
	}
	if _, ok := store.meals[meal.ID]; !ok {
		t.Fatal("deleting template removed the applied meal")
	}

	// Name conflict on apply.
	second, err := service.CreateMealTemplate(ctx, "nutri-1", false, MealTemplateInput{
		Name:  "Café da manhã",
		Hour:  "08:00",
		Foods: []librarySchema.MealTemplateFood{mealFood(1, 0)},
	})
	if err != nil {
		t.Fatalf("second create failed: %v", err)
	}
	if _, err := service.ApplyMealTemplate(ctx, "nutri-1", second.ID, "student-1"); !errors.Is(err, ErrAlreadyExists) {
		t.Fatalf("duplicated meal name must be ErrAlreadyExists, got %v", err)
	}
	// Same name for another student is fine.
	if _, err := service.ApplyMealTemplate(ctx, "nutri-1", second.ID, "student-2"); err != nil {
		t.Fatalf("same meal name for another student should be allowed: %v", err)
	}

	// Another nutritionist cannot apply (strict ownership).
	if _, err := service.ApplyMealTemplate(ctx, "nutri-2", second.ID, "student-3"); !errors.Is(err, ErrNotFound) {
		t.Fatalf("other nutritionist apply must be ErrNotFound, got %v", err)
	}
	// Missing template.
	if _, err := service.ApplyMealTemplate(ctx, "nutri-1", 9999, "student-3"); !errors.Is(err, ErrNotFound) {
		t.Fatalf("missing template must be ErrNotFound, got %v", err)
	}
}

func TestApplyMealTemplateOrderingValidationAndFoodReferences(t *testing.T) {
	store := newFakeStore()
	store.visibleFoods[1] = true
	store.visibleFoods[2] = true
	service := NewService(store)
	ctx := context.Background()
	stubFreePlan(t)

	// Out-of-order foods are applied in position order.
	template, err := service.CreateMealTemplate(ctx, "nutri-1", false, MealTemplateInput{
		Name:  "Desordenado",
		Hour:  "10:00",
		Foods: []librarySchema.MealTemplateFood{mealFood(2, 0), mealFood(1, 0)},
	})
	if err != nil {
		t.Fatalf("create failed: %v", err)
	}
	// Force positions out of order directly in the store.
	storedTemplate := store.mealTemplates[template.ID]
	storedTemplate.Foods[0].Position = 2
	storedTemplate.Foods[1].Position = 1
	store.mealTemplates[template.ID] = storedTemplate

	meal, err := service.ApplyMealTemplate(ctx, "nutri-1", template.ID, "student-1")
	if err != nil {
		t.Fatalf("apply failed: %v", err)
	}
	if len(meal.Foods) != 2 || meal.Foods[0].MealFood != 1 || meal.Foods[1].MealFood != 2 {
		t.Fatalf("foods should be applied in position order: %+v", meal.Foods)
	}

	// Food that became invisible before applying is rejected.
	store.visibleFoods[1] = false
	if _, err := service.ApplyMealTemplate(ctx, "nutri-1", template.ID, "student-2"); !errors.Is(err, ErrInvalidFood) {
		t.Fatalf("invisible food at apply must be ErrInvalidFood, got %v", err)
	}
	store.visibleFoods[1] = true

	// A template with no foods (e.g. corrupted data) cannot be applied.
	emptyMeal := librarySchema.MealTemplate{Name: "Vazio", Hour: "10:00", AuthorID: "nutri-1"}
	emptyMeal.ID = store.id()
	store.mealTemplates[emptyMeal.ID] = emptyMeal
	if _, err := service.ApplyMealTemplate(ctx, "nutri-1", emptyMeal.ID, "student-3"); !errors.Is(err, ErrInvalidInput) {
		t.Fatalf("empty meal template must be ErrInvalidInput, got %v", err)
	}
}

func TestApplyMealTemplateNotBlockedByLibraryLimit(t *testing.T) {
	store := newFakeStore()
	store.visibleFoods[1] = true
	service := NewService(store)
	ctx := context.Background()
	stubFreePlan(t)

	var first librarySchema.MealTemplate
	for i := 0; i < entitlements.FreeMealTemplatesLimit; i++ {
		created, err := service.CreateMealTemplate(ctx, "nutri-1", false, MealTemplateInput{
			Name:  fmt.Sprintf("Refeição %d", i),
			Hour:  "10:00",
			Foods: []librarySchema.MealTemplateFood{mealFood(1, 0)},
		})
		if err != nil {
			t.Fatalf("create %d failed: %v", i, err)
		}
		if i == 0 {
			first = created
		}
	}
	if _, err := service.ApplyMealTemplate(ctx, "nutri-1", first.ID, "student-1"); err != nil {
		t.Fatalf("apply at library limit must be allowed: %v", err)
	}
}

func TestValidateTemplateName(t *testing.T) {
	if name, err := validateTemplateName("  ok  "); err != nil || name != "ok" {
		t.Fatalf("unexpected result: %q %v", name, err)
	}
	if _, err := validateTemplateName(""); !errors.Is(err, ErrInvalidInput) {
		t.Fatalf("empty name must fail, got %v", err)
	}
	// Multi-byte characters count by rune, not byte.
	if _, err := validateTemplateName(strings.Repeat("é", 120)); err != nil {
		t.Fatalf("120 accents should be valid: %v", err)
	}
	if _, err := validateTemplateName(strings.Repeat("é", 121)); !errors.Is(err, ErrInvalidInput) {
		t.Fatalf("121 accents must fail, got %v", err)
	}
}
