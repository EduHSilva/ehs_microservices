package library

import (
	"context"
	"errors"
	"sort"
	"strings"

	dietSchema "health/schemas/diet"
	librarySchema "health/schemas/library"
	workoutSchema "health/schemas/workout"
	"health/service/plan"

	"gorm.io/gorm"
)

const maxTemplateNameLength = 120

var (
	ErrNotFound        = errors.New("not found")
	ErrAlreadyExists   = errors.New("already exists")
	ErrDayConflict     = errors.New("day conflict")
	ErrInvalidExercise = errors.New("invalid exercise")
	ErrInvalidFood     = errors.New("invalid food")
	ErrInvalidInput    = errors.New("invalid input")
)

// Store is the persistence contract of the library service. It is an interface
// so the service can be tested with an in-memory store.
type Store interface {
	ListWorkoutTemplates(ctx context.Context, authorID string) ([]librarySchema.WorkoutTemplate, error)
	GetWorkoutTemplate(ctx context.Context, authorID string, id uint) (librarySchema.WorkoutTemplate, bool, error)
	CountWorkoutTemplates(ctx context.Context, authorID string) (int, error)
	InsertWorkoutTemplate(ctx context.Context, template *librarySchema.WorkoutTemplate) error
	UpdateWorkoutTemplate(ctx context.Context, template *librarySchema.WorkoutTemplate) error
	DeleteWorkoutTemplate(ctx context.Context, authorID string, id uint) (librarySchema.WorkoutTemplate, bool, error)

	ListMealTemplates(ctx context.Context, authorID string) ([]librarySchema.MealTemplate, error)
	GetMealTemplate(ctx context.Context, authorID string, id uint) (librarySchema.MealTemplate, bool, error)
	CountMealTemplates(ctx context.Context, authorID string) (int, error)
	InsertMealTemplate(ctx context.Context, template *librarySchema.MealTemplate) error
	UpdateMealTemplate(ctx context.Context, template *librarySchema.MealTemplate) error
	DeleteMealTemplate(ctx context.Context, authorID string, id uint) (librarySchema.MealTemplate, bool, error)

	ExercisesVisible(ctx context.Context, authorID string, ids []uint) (map[uint]bool, error)
	FoodsVisible(ctx context.Context, authorID string, ids []uint) (map[uint]bool, error)

	WorkoutNameTaken(ctx context.Context, studentID, name string) (bool, error)
	WorkoutDayTaken(ctx context.Context, studentID string, day uint) (bool, error)
	InsertWorkout(ctx context.Context, work *workoutSchema.Workout) error
	WorkoutForStudent(ctx context.Context, studentID string, workoutID uint) (workoutSchema.Workout, bool, error)

	MealNameTaken(ctx context.Context, studentID, name string) (bool, error)
	InsertMeal(ctx context.Context, meal *dietSchema.Meal) error
}

// WorkoutTemplateInput is the normalized content to create/update a template.
type WorkoutTemplateInput struct {
	Name      string
	DayOfWeek uint
	Exercises []librarySchema.WorkoutTemplateExercise
}

// MealTemplateInput is the normalized content to create/update a template.
type MealTemplateInput struct {
	Name  string
	Hour  string
	Foods []librarySchema.MealTemplateFood
}

// Service implements the template library and its snapshot application.
type Service struct {
	store Store
}

func NewService(store Store) *Service {
	return &Service{store: store}
}

func normalizeWorkoutExercises(exercises []librarySchema.WorkoutTemplateExercise) []librarySchema.WorkoutTemplateExercise {
	normalized := make([]librarySchema.WorkoutTemplateExercise, 0, len(exercises))
	for i, exercise := range exercises {
		exercise.Model = gorm.Model{}
		exercise.TemplateID = 0
		exercise.Position = i + 1
		normalized = append(normalized, exercise)
	}
	return normalized
}

func normalizeMealFoods(foods []librarySchema.MealTemplateFood) []librarySchema.MealTemplateFood {
	normalized := make([]librarySchema.MealTemplateFood, 0, len(foods))
	for i, food := range foods {
		food.Model = gorm.Model{}
		food.TemplateID = 0
		food.Position = i + 1
		normalized = append(normalized, food)
	}
	return normalized
}

func validateTemplateName(name string) (string, error) {
	name = strings.TrimSpace(name)
	if name == "" || len([]rune(name)) > maxTemplateNameLength {
		return "", ErrInvalidInput
	}
	return name, nil
}

func (s *Service) validateExerciseReferences(ctx context.Context, authorID string, exercises []librarySchema.WorkoutTemplateExercise) error {
	ids := make([]uint, 0, len(exercises))
	seen := make(map[uint]bool, len(exercises))
	for _, exercise := range exercises {
		if seen[exercise.ExerciseID] {
			continue
		}
		seen[exercise.ExerciseID] = true
		ids = append(ids, exercise.ExerciseID)
	}
	visible, err := s.store.ExercisesVisible(ctx, authorID, ids)
	if err != nil {
		return err
	}
	for _, id := range ids {
		if !visible[id] {
			return ErrInvalidExercise
		}
	}
	return nil
}

func (s *Service) validateFoodReferences(ctx context.Context, authorID string, foods []librarySchema.MealTemplateFood) error {
	ids := make([]uint, 0, len(foods))
	seen := make(map[uint]bool, len(foods))
	for _, food := range foods {
		if seen[food.FoodID] {
			continue
		}
		seen[food.FoodID] = true
		ids = append(ids, food.FoodID)
	}
	visible, err := s.store.FoodsVisible(ctx, authorID, ids)
	if err != nil {
		return err
	}
	for _, id := range ids {
		if !visible[id] {
			return ErrInvalidFood
		}
	}
	return nil
}

func (s *Service) ListWorkoutTemplates(ctx context.Context, authorID string) ([]librarySchema.WorkoutTemplate, error) {
	return s.store.ListWorkoutTemplates(ctx, authorID)
}

func (s *Service) GetWorkoutTemplate(ctx context.Context, authorID string, id uint) (librarySchema.WorkoutTemplate, error) {
	template, found, err := s.store.GetWorkoutTemplate(ctx, authorID, id)
	if err != nil {
		return librarySchema.WorkoutTemplate{}, err
	}
	if !found {
		return librarySchema.WorkoutTemplate{}, ErrNotFound
	}
	return template, nil
}

func (s *Service) CreateWorkoutTemplate(ctx context.Context, authorID string, admin bool, input WorkoutTemplateInput) (librarySchema.WorkoutTemplate, error) {
	name, err := validateTemplateName(input.Name)
	if err != nil {
		return librarySchema.WorkoutTemplate{}, err
	}
	if input.DayOfWeek > 7 {
		return librarySchema.WorkoutTemplate{}, ErrInvalidInput
	}
	exercises := normalizeWorkoutExercises(input.Exercises)
	if len(exercises) == 0 {
		return librarySchema.WorkoutTemplate{}, ErrInvalidInput
	}
	if err := s.validateExerciseReferences(ctx, authorID, exercises); err != nil {
		return librarySchema.WorkoutTemplate{}, err
	}

	current, err := s.store.CountWorkoutTemplates(ctx, authorID)
	if err != nil {
		return librarySchema.WorkoutTemplate{}, err
	}
	if exceeded := plan.CheckWorkoutTemplates(authorID, admin, current); exceeded != nil {
		return librarySchema.WorkoutTemplate{}, exceeded
	}

	template := librarySchema.WorkoutTemplate{
		Name:      name,
		AuthorID:  authorID,
		DayOfWeek: input.DayOfWeek,
		Exercises: exercises,
	}
	if err := s.store.InsertWorkoutTemplate(ctx, &template); err != nil {
		return librarySchema.WorkoutTemplate{}, err
	}
	return template, nil
}

func (s *Service) UpdateWorkoutTemplate(ctx context.Context, authorID string, id uint, input WorkoutTemplateInput) (librarySchema.WorkoutTemplate, error) {
	template, err := s.GetWorkoutTemplate(ctx, authorID, id)
	if err != nil {
		return librarySchema.WorkoutTemplate{}, err
	}
	name, err := validateTemplateName(input.Name)
	if err != nil {
		return librarySchema.WorkoutTemplate{}, err
	}
	if input.DayOfWeek > 7 {
		return librarySchema.WorkoutTemplate{}, ErrInvalidInput
	}
	exercises := normalizeWorkoutExercises(input.Exercises)
	if len(exercises) == 0 {
		return librarySchema.WorkoutTemplate{}, ErrInvalidInput
	}
	if err := s.validateExerciseReferences(ctx, authorID, exercises); err != nil {
		return librarySchema.WorkoutTemplate{}, err
	}

	template.Name = name
	template.DayOfWeek = input.DayOfWeek
	template.Exercises = exercises
	if err := s.store.UpdateWorkoutTemplate(ctx, &template); err != nil {
		return librarySchema.WorkoutTemplate{}, err
	}
	return template, nil
}

func (s *Service) DeleteWorkoutTemplate(ctx context.Context, authorID string, id uint) (librarySchema.WorkoutTemplate, error) {
	template, found, err := s.store.DeleteWorkoutTemplate(ctx, authorID, id)
	if err != nil {
		return librarySchema.WorkoutTemplate{}, err
	}
	if !found {
		return librarySchema.WorkoutTemplate{}, ErrNotFound
	}
	return template, nil
}

func sortedWorkoutTemplateExercises(exercises []librarySchema.WorkoutTemplateExercise) []librarySchema.WorkoutTemplateExercise {
	sorted := make([]librarySchema.WorkoutTemplateExercise, len(exercises))
	copy(sorted, exercises)
	sort.SliceStable(sorted, func(i, j int) bool {
		if sorted[i].Position == sorted[j].Position {
			return sorted[i].ID < sorted[j].ID
		}
		return sorted[i].Position < sorted[j].Position
	})
	return sorted
}

// ApplyWorkoutTemplate copies the template content into a brand-new workout of
// the student. There is no link between the copy and the template.
func (s *Service) ApplyWorkoutTemplate(ctx context.Context, authorID string, templateID uint, studentID, nameOverride string, dayOverride *uint) (workoutSchema.Workout, error) {
	template, err := s.GetWorkoutTemplate(ctx, authorID, templateID)
	if err != nil {
		return workoutSchema.Workout{}, err
	}

	name := strings.TrimSpace(nameOverride)
	if name == "" {
		name = template.Name
	}
	if len([]rune(name)) > maxTemplateNameLength {
		return workoutSchema.Workout{}, ErrInvalidInput
	}
	day := template.DayOfWeek
	if dayOverride != nil {
		day = *dayOverride
	}
	if day > 7 {
		return workoutSchema.Workout{}, ErrInvalidInput
	}

	takenName, err := s.store.WorkoutNameTaken(ctx, studentID, name)
	if err != nil {
		return workoutSchema.Workout{}, err
	}
	if takenName {
		return workoutSchema.Workout{}, ErrAlreadyExists
	}
	if day > 0 {
		takenDay, err := s.store.WorkoutDayTaken(ctx, studentID, day)
		if err != nil {
			return workoutSchema.Workout{}, err
		}
		if takenDay {
			return workoutSchema.Workout{}, ErrDayConflict
		}
	}

	work := workoutSchema.Workout{
		Name:      name,
		StudentID: studentID,
		AuthorID:  authorID,
		DayOfWeek: day,
	}
	exercises := sortedWorkoutTemplateExercises(template.Exercises)
	for i, exercise := range exercises {
		position := exercise.Position
		if position <= 0 {
			position = i + 1
		}
		work.Exercises = append(work.Exercises, workoutSchema.ExerciseWorkout{
			ExerciseID:       exercise.ExerciseID,
			Series:           exercise.Series,
			Load:             exercise.Load,
			RestSeconds:      exercise.RestSeconds,
			Repetitions:      exercise.Repetitions,
			DurationSeconds:  exercise.DurationSeconds,
			Notes:            exercise.Notes,
			Position:         position,
			Technique:        exercise.Technique,
			TechniqueSets:    exercise.TechniqueSets,
			DropPercent:      exercise.DropPercent,
			RestPauseSeconds: exercise.RestPauseSeconds,
			RestPauseReps:    exercise.RestPauseReps,
			TechniqueGroup:   exercise.TechniqueGroup,
		})
	}

	if err := s.store.InsertWorkout(ctx, &work); err != nil {
		return workoutSchema.Workout{}, err
	}
	return work, nil
}

// SaveWorkoutAsTemplate snapshots an existing workout of the student as a new
// template owned by the professional. It shares the same plan gate as creating
// a template manually.
func (s *Service) SaveWorkoutAsTemplate(ctx context.Context, authorID string, admin bool, studentID string, workoutID uint, nameOverride string) (librarySchema.WorkoutTemplate, error) {
	if workoutID == 0 {
		return librarySchema.WorkoutTemplate{}, ErrInvalidInput
	}
	source, found, err := s.store.WorkoutForStudent(ctx, studentID, workoutID)
	if err != nil {
		return librarySchema.WorkoutTemplate{}, err
	}
	if !found {
		return librarySchema.WorkoutTemplate{}, ErrNotFound
	}

	name := strings.TrimSpace(nameOverride)
	if name == "" {
		name = source.Name
	}
	exercises := make([]librarySchema.WorkoutTemplateExercise, 0, len(source.Exercises))
	for _, exercise := range source.Exercises {
		exercises = append(exercises, librarySchema.WorkoutTemplateExercise{
			ExerciseID:       exercise.ExerciseID,
			Series:           exercise.Series,
			Load:             exercise.Load,
			RestSeconds:      exercise.RestSeconds,
			Repetitions:      exercise.Repetitions,
			DurationSeconds:  exercise.DurationSeconds,
			Notes:            exercise.Notes,
			Position:         exercise.Position,
			Technique:        exercise.Technique,
			TechniqueSets:    exercise.TechniqueSets,
			DropPercent:      exercise.DropPercent,
			RestPauseSeconds: exercise.RestPauseSeconds,
			RestPauseReps:    exercise.RestPauseReps,
			TechniqueGroup:   exercise.TechniqueGroup,
		})
	}

	sort.SliceStable(exercises, func(i, j int) bool {
		return exercises[i].Position < exercises[j].Position
	})
	return s.CreateWorkoutTemplate(ctx, authorID, admin, WorkoutTemplateInput{
		Name:      name,
		DayOfWeek: source.DayOfWeek,
		Exercises: exercises,
	})
}

func (s *Service) ListMealTemplates(ctx context.Context, authorID string) ([]librarySchema.MealTemplate, error) {
	return s.store.ListMealTemplates(ctx, authorID)
}

func (s *Service) GetMealTemplate(ctx context.Context, authorID string, id uint) (librarySchema.MealTemplate, error) {
	template, found, err := s.store.GetMealTemplate(ctx, authorID, id)
	if err != nil {
		return librarySchema.MealTemplate{}, err
	}
	if !found {
		return librarySchema.MealTemplate{}, ErrNotFound
	}
	return template, nil
}

func (s *Service) CreateMealTemplate(ctx context.Context, authorID string, admin bool, input MealTemplateInput) (librarySchema.MealTemplate, error) {
	name, err := validateTemplateName(input.Name)
	if err != nil {
		return librarySchema.MealTemplate{}, err
	}
	hour := strings.TrimSpace(input.Hour)
	if hour == "" {
		return librarySchema.MealTemplate{}, ErrInvalidInput
	}
	foods := normalizeMealFoods(input.Foods)
	if len(foods) == 0 {
		return librarySchema.MealTemplate{}, ErrInvalidInput
	}
	if err := s.validateFoodReferences(ctx, authorID, foods); err != nil {
		return librarySchema.MealTemplate{}, err
	}

	current, err := s.store.CountMealTemplates(ctx, authorID)
	if err != nil {
		return librarySchema.MealTemplate{}, err
	}
	if exceeded := plan.CheckMealTemplates(authorID, admin, current); exceeded != nil {
		return librarySchema.MealTemplate{}, exceeded
	}

	template := librarySchema.MealTemplate{
		Name:     name,
		Hour:     hour,
		AuthorID: authorID,
		Foods:    foods,
	}
	if err := s.store.InsertMealTemplate(ctx, &template); err != nil {
		return librarySchema.MealTemplate{}, err
	}
	return template, nil
}

func (s *Service) UpdateMealTemplate(ctx context.Context, authorID string, id uint, input MealTemplateInput) (librarySchema.MealTemplate, error) {
	template, err := s.GetMealTemplate(ctx, authorID, id)
	if err != nil {
		return librarySchema.MealTemplate{}, err
	}
	name, err := validateTemplateName(input.Name)
	if err != nil {
		return librarySchema.MealTemplate{}, err
	}
	hour := strings.TrimSpace(input.Hour)
	if hour == "" {
		return librarySchema.MealTemplate{}, ErrInvalidInput
	}
	foods := normalizeMealFoods(input.Foods)
	if len(foods) == 0 {
		return librarySchema.MealTemplate{}, ErrInvalidInput
	}
	if err := s.validateFoodReferences(ctx, authorID, foods); err != nil {
		return librarySchema.MealTemplate{}, err
	}

	template.Name = name
	template.Hour = hour
	template.Foods = foods
	if err := s.store.UpdateMealTemplate(ctx, &template); err != nil {
		return librarySchema.MealTemplate{}, err
	}
	return template, nil
}

func (s *Service) DeleteMealTemplate(ctx context.Context, authorID string, id uint) (librarySchema.MealTemplate, error) {
	template, found, err := s.store.DeleteMealTemplate(ctx, authorID, id)
	if err != nil {
		return librarySchema.MealTemplate{}, err
	}
	if !found {
		return librarySchema.MealTemplate{}, ErrNotFound
	}
	return template, nil
}

func sortedMealTemplateFoods(foods []librarySchema.MealTemplateFood) []librarySchema.MealTemplateFood {
	sorted := make([]librarySchema.MealTemplateFood, len(foods))
	copy(sorted, foods)
	sort.SliceStable(sorted, func(i, j int) bool {
		if sorted[i].Position == sorted[j].Position {
			return sorted[i].ID < sorted[j].ID
		}
		return sorted[i].Position < sorted[j].Position
	})
	return sorted
}

// ApplyMealTemplate copies the template content into a brand-new meal of the
// student. There is no link between the copy and the template.
func (s *Service) ApplyMealTemplate(ctx context.Context, authorID string, templateID uint, studentID string) (dietSchema.Meal, error) {
	template, err := s.GetMealTemplate(ctx, authorID, templateID)
	if err != nil {
		return dietSchema.Meal{}, err
	}

	foods := sortedMealTemplateFoods(template.Foods)
	if len(foods) == 0 {
		return dietSchema.Meal{}, ErrInvalidInput
	}
	if err := s.validateFoodReferences(ctx, authorID, foods); err != nil {
		return dietSchema.Meal{}, err
	}

	takenName, err := s.store.MealNameTaken(ctx, studentID, template.Name)
	if err != nil {
		return dietSchema.Meal{}, err
	}
	if takenName {
		return dietSchema.Meal{}, ErrAlreadyExists
	}

	meal := dietSchema.Meal{
		Name:      template.Name,
		Hour:      template.Hour,
		StudentID: studentID,
		AuthorID:  authorID,
	}
	for _, food := range foods {
		meal.Foods = append(meal.Foods, dietSchema.MealFood{
			MealFood:    food.FoodID,
			Quantity:    food.Quantity,
			Observation: food.Observation,
		})
	}

	if err := s.store.InsertMeal(ctx, &meal); err != nil {
		return dietSchema.Meal{}, err
	}
	return meal, nil
}
