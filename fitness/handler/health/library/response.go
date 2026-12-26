package library

import (
	"time"

	workoutHandler "health/handler/health/workout"
	librarySchema "health/schemas/library"
	workoutSchema "health/schemas/workout"
)

type WorkoutTemplateExerciseResponse struct {
	ID               uint    `json:"id"`
	ExerciseID       uint    `json:"exercise_id"`
	Name             string  `json:"name"`
	BodyPart         string  `json:"body_part"`
	Target           string  `json:"target"`
	Instructions     string  `json:"instructions"`
	Load             float64 `json:"load"`
	Series           int     `json:"series"`
	RestSeconds      int     `json:"rest_seconds"`
	Repetitions      int     `json:"repetitions"`
	DurationSeconds  uint    `json:"duration_seconds"`
	ImageUrl         string  `json:"image_url,omitempty"`
	Notes            string  `json:"notes"`
	Position         int     `json:"position"`
	Custom           bool    `json:"custom,omitempty"`
	Technique        string  `json:"technique"`
	TechniqueSets    int     `json:"technique_sets"`
	DropPercent      int     `json:"drop_percent"`
	RestPauseSeconds int     `json:"rest_pause_seconds"`
	RestPauseReps    int     `json:"rest_pause_reps"`
	TechniqueGroup   int     `json:"technique_group"`
}

type WorkoutTemplateResponse struct {
	ID        uint                              `json:"id"`
	CreateAt  time.Time                         `json:"createAt"`
	UpdateAt  time.Time                         `json:"updateAt"`
	Name      string                            `json:"name"`
	AuthorID  string                            `json:"author_id"`
	DayOfWeek uint                              `json:"day_of_week"`
	Exercises []WorkoutTemplateExerciseResponse `json:"exercises"`
}

func ConvertWorkoutTemplateExercise(exercise librarySchema.WorkoutTemplateExercise, locale any) WorkoutTemplateExerciseResponse {
	base := workoutHandler.ConvertExerciseToResponse(workoutSchema.ExerciseWorkout{
		ExerciseID:       exercise.ExerciseID,
		Exercise:         exercise.Exercise,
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
	}, locale)

	return WorkoutTemplateExerciseResponse{
		ID:               base.ID,
		ExerciseID:       exercise.ExerciseID,
		Name:             base.Name,
		BodyPart:         base.BodyPart,
		Target:           base.Target,
		Instructions:     base.Instructions,
		Load:             exercise.Load,
		Series:           exercise.Series,
		RestSeconds:      exercise.RestSeconds,
		Repetitions:      exercise.Repetitions,
		DurationSeconds:  exercise.DurationSeconds,
		ImageUrl:         base.ImageUrl,
		Notes:            exercise.Notes,
		Position:         exercise.Position,
		Custom:           base.Custom,
		Technique:        exercise.Technique,
		TechniqueSets:    exercise.TechniqueSets,
		DropPercent:      exercise.DropPercent,
		RestPauseSeconds: exercise.RestPauseSeconds,
		RestPauseReps:    exercise.RestPauseReps,
		TechniqueGroup:   exercise.TechniqueGroup,
	}
}

func ConvertWorkoutTemplate(template *librarySchema.WorkoutTemplate, locale any) WorkoutTemplateResponse {
	exercises := make([]WorkoutTemplateExerciseResponse, len(template.Exercises))
	for i, exercise := range template.Exercises {
		exercises[i] = ConvertWorkoutTemplateExercise(exercise, locale)
	}

	return WorkoutTemplateResponse{
		ID:        template.ID,
		CreateAt:  template.CreatedAt,
		UpdateAt:  template.UpdatedAt,
		Name:      template.Name,
		AuthorID:  template.AuthorID,
		DayOfWeek: template.DayOfWeek,
		Exercises: exercises,
	}
}

type MealTemplateFoodResponse struct {
	TagID        uint    `json:"tag_id"`
	FoodID       uint    `json:"food_id"`
	FoodName     string  `json:"food_name"`
	Quantity     int     `json:"quantity"`
	Observation  string  `json:"observation"`
	Calories     float64 `json:"calories"`
	Protein      float64 `json:"protein"`
	Carbs        float64 `json:"carbs"`
	Fat          float64 `json:"fat"`
	Fiber        float64 `json:"fiber"`
	PortionLabel string  `json:"portion_label"`
	PortionGrams float64 `json:"portion_grams"`
	Position     int     `json:"position"`
}

type WorkoutTemplateListResponse struct {
	Message string                    `json:"message"`
	Data    []WorkoutTemplateResponse `json:"data"`
}

type WorkoutTemplateEnvelope struct {
	Message string                  `json:"message"`
	Data    WorkoutTemplateResponse `json:"data"`
}

type MealTemplateResponse struct {
	ID       uint                       `json:"id"`
	CreateAt time.Time                  `json:"createAt"`
	UpdateAt time.Time                  `json:"updateAt"`
	Name     string                     `json:"name"`
	Hour     string                     `json:"hour"`
	AuthorID string                     `json:"author_id"`
	Foods    []MealTemplateFoodResponse `json:"foods"`
}

func ConvertMealTemplate(template *librarySchema.MealTemplate) MealTemplateResponse {
	foods := make([]MealTemplateFoodResponse, len(template.Foods))
	for i, food := range template.Foods {
		foods[i] = MealTemplateFoodResponse{
			TagID:        food.FoodID,
			FoodID:       food.FoodID,
			FoodName:     food.Food.Name,
			Quantity:     food.Quantity,
			Observation:  food.Observation,
			Calories:     food.Food.Calories,
			Protein:      food.Food.Protein,
			Carbs:        food.Food.Carbs,
			Fat:          food.Food.Fat,
			Fiber:        food.Food.Fiber,
			PortionLabel: food.Food.PortionLabel,
			PortionGrams: food.Food.PortionGrams,
			Position:     food.Position,
		}
	}

	return MealTemplateResponse{
		ID:       template.ID,
		CreateAt: template.CreatedAt,
		UpdateAt: template.UpdatedAt,
		Name:     template.Name,
		Hour:     template.Hour,
		AuthorID: template.AuthorID,
		Foods:    foods,
	}
}

type MealTemplateListResponse struct {
	Message string                 `json:"message"`
	Data    []MealTemplateResponse `json:"data"`
}

type MealTemplateEnvelope struct {
	Message string               `json:"message"`
	Data    MealTemplateResponse `json:"data"`
}
