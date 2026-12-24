package library

import (
	"strings"

	dietHandler "health/handler/health/diet"
	workoutHandler "health/handler/health/workout"
	"health/helper"
	librarySchema "health/schemas/library"
)

const maxTemplateNameLength = 120

type SaveWorkoutTemplateRequest struct {
	Name      string `json:"name"`
	DayOfWeek *uint  `json:"day_of_week"`
	// DayOfWeekCamel is accepted as an alias for day_of_week.
	DayOfWeekCamel *uint                                   `json:"dayOfWeek"`
	Exercises      []workoutHandler.ExerciseWorkoutRequest `json:"exercises"`
}

func (r SaveWorkoutTemplateRequest) Day() uint {
	if r.DayOfWeek != nil {
		return *r.DayOfWeek
	}
	if r.DayOfWeekCamel != nil {
		return *r.DayOfWeekCamel
	}
	return 0
}

func (r SaveWorkoutTemplateRequest) Validate() error {
	name := strings.TrimSpace(r.Name)
	if name == "" {
		return helper.ErrParamIsRequired("name", "string")
	}
	if len([]rune(name)) > maxTemplateNameLength {
		return helper.ErrParamIsRequired("name", "text up to 120 characters")
	}
	if r.Day() > 7 {
		return helper.ErrParamIsRequired("day_of_week", "value between 0 and 7")
	}
	if len(r.Exercises) == 0 {
		return helper.ErrParamIsRequired("exercises", "exercise")
	}
	return workoutHandler.ValidateWorkoutTechniques(r.Exercises)
}

func (r SaveWorkoutTemplateRequest) ExercisesInput() []librarySchema.WorkoutTemplateExercise {
	exercises := make([]librarySchema.WorkoutTemplateExercise, 0, len(r.Exercises))
	for i, request := range r.Exercises {
		built := workoutHandler.BuildExerciseWorkout(request, 0, i+1)
		exercises = append(exercises, librarySchema.WorkoutTemplateExercise{
			ExerciseID:       built.ExerciseID,
			Series:           built.Series,
			Load:             built.Load,
			RestSeconds:      built.RestSeconds,
			Repetitions:      built.Repetitions,
			DurationSeconds:  built.DurationSeconds,
			Notes:            built.Notes,
			Position:         built.Position,
			Technique:        built.Technique,
			TechniqueSets:    built.TechniqueSets,
			DropPercent:      built.DropPercent,
			RestPauseSeconds: built.RestPauseSeconds,
			RestPauseReps:    built.RestPauseReps,
			TechniqueGroup:   built.TechniqueGroup,
		})
	}
	return exercises
}

type ApplyWorkoutTemplateRequest struct {
	StudentID      string `json:"student_id"`
	Name           string `json:"name"`
	DayOfWeek      *uint  `json:"day_of_week"`
	DayOfWeekCamel *uint  `json:"dayOfWeek"`
}

func (r ApplyWorkoutTemplateRequest) DayOverride() *uint {
	if r.DayOfWeek != nil {
		value := *r.DayOfWeek
		return &value
	}
	if r.DayOfWeekCamel != nil {
		value := *r.DayOfWeekCamel
		return &value
	}
	return nil
}

func (r ApplyWorkoutTemplateRequest) Validate() error {
	if len([]rune(strings.TrimSpace(r.Name))) > maxTemplateNameLength {
		return helper.ErrParamIsRequired("name", "text up to 120 characters")
	}
	if day := r.DayOverride(); day != nil && *day > 7 {
		return helper.ErrParamIsRequired("day_of_week", "value between 0 and 7")
	}
	return nil
}

type SaveWorkoutFromWorkoutRequest struct {
	WorkoutID uint   `json:"workout_id"`
	StudentID string `json:"student_id"`
	Name      string `json:"name"`
}

func (r SaveWorkoutFromWorkoutRequest) Validate() error {
	if r.WorkoutID == 0 {
		return helper.ErrParamIsRequired("workout_id", "integer")
	}
	if len([]rune(strings.TrimSpace(r.Name))) > maxTemplateNameLength {
		return helper.ErrParamIsRequired("name", "text up to 120 characters")
	}
	return nil
}

type SaveMealTemplateRequest struct {
	Name  string                    `json:"name"`
	Hour  string                    `json:"hour"`
	Foods []dietHandler.FoodRequest `json:"foods"`
}

func (r SaveMealTemplateRequest) Validate() error {
	name := strings.TrimSpace(r.Name)
	if name == "" {
		return helper.ErrParamIsRequired("name", "string")
	}
	if len([]rune(name)) > maxTemplateNameLength {
		return helper.ErrParamIsRequired("name", "text up to 120 characters")
	}
	if strings.TrimSpace(r.Hour) == "" {
		return helper.ErrParamIsRequired("hour", "string")
	}
	if len(r.Foods) == 0 {
		return helper.ErrParamIsRequired("foods", "food")
	}
	return nil
}

func (r SaveMealTemplateRequest) FoodsInput() []librarySchema.MealTemplateFood {
	foods := make([]librarySchema.MealTemplateFood, 0, len(r.Foods))
	for i, food := range r.Foods {
		foods = append(foods, librarySchema.MealTemplateFood{
			FoodID:      food.FoodID,
			Quantity:    food.Quantity,
			Observation: food.Observation,
			Position:    i + 1,
		})
	}
	return foods
}

type ApplyMealTemplateRequest struct {
	StudentID string `json:"student_id"`
}

func (r ApplyMealTemplateRequest) Validate() error {
	return nil
}
