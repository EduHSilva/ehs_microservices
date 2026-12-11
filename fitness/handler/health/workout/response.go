package workout

import (
	"time"

	"health/schemas/workout"
)

type ResponseExercises struct {
	Message string               `json:"message"`
	Data    ResponseDataExercise `json:"data"`
}

type ResponseDataExercise struct {
	ID              uint    `json:"id"`
	Name            string  `json:"name"`
	BodyPart        string  `json:"body_part"`
	Target          string  `json:"target"`
	Instructions    string  `json:"instructions"`
	Load            float64 `json:"load,omitempty"`
	Series          int     `json:"series,omitempty"`
	RestSeconds     int     `json:"rest_seconds,omitempty"`
	Repetitions     int     `json:"repetitions,omitempty"`
	DurationSeconds uint    `json:"duration_seconds,omitempty"`
	ImageUrl        string  `json:"image_url,omitempty"`
	Notes           string  `json:"notes,omitempty"`
	Custom          bool    `json:"custom,omitempty"`
	// Advanced technique of this exercise in the workout (empty = normal sets).
	Technique        string `json:"technique,omitempty"`
	TechniqueSets    int    `json:"technique_sets,omitempty"`
	DropPercent      int    `json:"drop_percent,omitempty"`
	RestPauseSeconds int    `json:"rest_pause_seconds,omitempty"`
	RestPauseReps    int    `json:"rest_pause_reps,omitempty"`
	TechniqueGroup   int    `json:"technique_group,omitempty"`
}

type ResponseData struct {
	ID        uint                   `json:"id"`
	CreateAt  time.Time              `json:"createAt"`
	UpdateAt  time.Time              `json:"updateAt"`
	DeletedAt time.Time              `json:"deletedAt,omitempty"`
	Name      string                 `json:"name"`
	DayOfWeek uint                   `json:"dayOfWeek"`
	StudentID string                 `json:"student_id"`
	AuthorID  string                 `json:"author_id"`
	Exercises []ResponseDataExercise `json:"exercises"`
}

type ResponseWorkout struct {
	Message string       `json:"message"`
	Data    ResponseData `json:"data"`
}

func ConvertExerciseToResponse(exercise workout.ExerciseWorkout, locale any) ResponseDataExercise {
	var name = ""
	var instructions = ""
	if locale == "pt_BR" {
		name = exercise.Exercise.NamePt
		instructions = exercise.Exercise.InstructionsPt
	} else {
		name = exercise.Exercise.Name
		instructions = exercise.Exercise.Instructions
	}

	return ResponseDataExercise{
		ID:               exercise.ExerciseID,
		Name:             name,
		BodyPart:         exercise.Exercise.BodyPart,
		Target:           exercise.Exercise.Target,
		Instructions:     instructions,
		Load:             exercise.Load,
		Series:           exercise.Series,
		RestSeconds:      exercise.RestSeconds,
		Repetitions:      exercise.Repetitions,
		DurationSeconds:  exercise.DurationSeconds,
		ImageUrl:         resolveExerciseImage(&exercise.Exercise),
		Notes:            exercise.Notes,
		Custom:           exercise.Exercise.AuthorID != "",
		Technique:        exercise.Technique,
		TechniqueSets:    exercise.TechniqueSets,
		DropPercent:      exercise.DropPercent,
		RestPauseSeconds: exercise.RestPauseSeconds,
		RestPauseReps:    exercise.RestPauseReps,
		TechniqueGroup:   exercise.TechniqueGroup,
	}
}

func ConvertWorkoutToWorkoutResponse(workout *workout.Workout, locale any) ResponseData {
	exercisesResponse := make([]ResponseDataExercise, len(workout.Exercises))

	for i, exercise := range workout.Exercises {
		exercisesResponse[i] = ConvertExerciseToResponse(exercise, locale)
	}

	return ResponseData{
		ID:        workout.ID,
		CreateAt:  workout.CreatedAt,
		UpdateAt:  workout.UpdatedAt,
		DeletedAt: workout.DeletedAt.Time,
		Name:      workout.Name,
		DayOfWeek: workout.DayOfWeek,
		StudentID: workout.StudentID,
		AuthorID:  workout.AuthorID,
		Exercises: exercisesResponse,
	}
}

// WorkoutLogResponse is the daily workout record exposed to the clients.
type WorkoutLogResponse struct {
	ID            uint    `json:"id"`
	EventDate     string  `json:"eventDate"`
	WorkoutID     uint    `json:"workout_id"`
	WorkoutName   string  `json:"workout_name"`
	CompletedAt   *string `json:"completed_at"`
	CardioMinutes float64 `json:"cardio_minutes"`
	Notes         string  `json:"notes"`
}

func ConvertWorkoutLogToResponse(entry *workout.WorkoutLog) WorkoutLogResponse {
	var completedAt *string
	if entry.CompletedAt != nil {
		formatted := entry.CompletedAt.UTC().Format(time.RFC3339)
		completedAt = &formatted
	}
	return WorkoutLogResponse{
		ID:            entry.ID,
		EventDate:     time.Time(entry.EventDate).Format(logDateLayout),
		WorkoutID:     entry.WorkoutID,
		WorkoutName:   entry.WorkoutName,
		CompletedAt:   completedAt,
		CardioMinutes: entry.CardioMinutes,
		Notes:         entry.Notes,
	}
}

// LoadChangeResponse reports the registered change. Created is false when the
// value matched the last known load and no row was appended.
type LoadChangeResponse struct {
	ID         uint    `json:"id"`
	Created    bool    `json:"created"`
	EventDate  string  `json:"eventDate"`
	WorkoutID  uint    `json:"workout_id"`
	ExerciseID uint    `json:"exercise_id"`
	Load       float64 `json:"load"`
}

func ConvertLoadChangeToResponse(change *workout.LoadChange, created bool) LoadChangeResponse {
	return LoadChangeResponse{
		ID:         change.ID,
		Created:    created,
		EventDate:  time.Time(change.EventDate).Format(logDateLayout),
		WorkoutID:  change.WorkoutID,
		ExerciseID: change.ExerciseID,
		Load:       change.Load,
	}
}
