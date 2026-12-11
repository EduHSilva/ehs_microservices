package workout

import (
	"strings"
	"testing"

	"health/schemas/workout"
)

func dropSetExercise() ExerciseWorkoutRequest {
	return ExerciseWorkoutRequest{
		ExerciseID:  1,
		Series:      3,
		Repetitions: 12,
		Technique:   workout.TechniqueDropSet,
	}
}

func restPauseExercise() ExerciseWorkoutRequest {
	return ExerciseWorkoutRequest{
		ExerciseID:  2,
		Series:      4,
		Repetitions: 8,
		Technique:   workout.TechniqueRestPause,
	}
}

func TestValidateWorkoutTechniques(t *testing.T) {
	tests := []struct {
		name      string
		exercises []ExerciseWorkoutRequest
		wantErr   string
	}{
		{
			name:      "plain exercises are retrocompatible",
			exercises: []ExerciseWorkoutRequest{{ExerciseID: 1, Series: 3, Repetitions: 12}},
		},
		{
			name:      "drop set and rest-pause accept defaults",
			exercises: []ExerciseWorkoutRequest{dropSetExercise(), restPauseExercise()},
		},
		{
			name: "bi-set with two grouped exercises",
			exercises: []ExerciseWorkoutRequest{
				{ExerciseID: 1, Series: 3, Repetitions: 12, Technique: workout.TechniqueBiSet, TechniqueGroup: 1},
				{ExerciseID: 2, Series: 3, Repetitions: 12, Technique: workout.TechniqueBiSet, TechniqueGroup: 1},
			},
		},
		{
			name:      "unknown technique",
			exercises: []ExerciseWorkoutRequest{{ExerciseID: 1, Technique: "cluster_set"}},
			wantErr:   "technique",
		},
		{
			name: "cardio cannot receive a technique",
			exercises: []ExerciseWorkoutRequest{
				{ExerciseID: 3, DurationSeconds: 600, Technique: workout.TechniqueDropSet},
			},
			wantErr: "cardio",
		},
		{
			name: "drop percent out of range",
			exercises: []ExerciseWorkoutRequest{
				func() ExerciseWorkoutRequest {
					exercise := dropSetExercise()
					exercise.DropPercent = 80
					return exercise
				}(),
			},
			wantErr: "drop_percent",
		},
		{
			name: "rest-pause seconds out of range",
			exercises: []ExerciseWorkoutRequest{
				func() ExerciseWorkoutRequest {
					exercise := restPauseExercise()
					exercise.RestPauseSeconds = 90
					return exercise
				}(),
			},
			wantErr: "rest_pause_seconds",
		},
		{
			name: "bi-set without group",
			exercises: []ExerciseWorkoutRequest{
				{ExerciseID: 1, Technique: workout.TechniqueBiSet},
				{ExerciseID: 2, Technique: workout.TechniqueBiSet},
			},
			wantErr: "technique_group",
		},
		{
			name: "bi-set needs exactly two exercises",
			exercises: []ExerciseWorkoutRequest{
				{ExerciseID: 1, Technique: workout.TechniqueBiSet, TechniqueGroup: 1},
				{ExerciseID: 2, Technique: workout.TechniqueBiSet, TechniqueGroup: 1},
				{ExerciseID: 3, Technique: workout.TechniqueBiSet, TechniqueGroup: 1},
			},
			wantErr: "exactly two",
		},
		{
			name: "bi-set group limited to 99",
			exercises: []ExerciseWorkoutRequest{
				{ExerciseID: 1, Technique: workout.TechniqueBiSet, TechniqueGroup: 100},
				{ExerciseID: 2, Technique: workout.TechniqueBiSet, TechniqueGroup: 100},
			},
			wantErr: "technique_group",
		},
	}

	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			err := ValidateWorkoutTechniques(tt.exercises)
			if tt.wantErr == "" {
				if err != nil {
					t.Fatalf("unexpected error: %v", err)
				}
				return
			}
			if err == nil || !strings.Contains(err.Error(), tt.wantErr) {
				t.Fatalf("error = %v, want containing %q", err, tt.wantErr)
			}
		})
	}
}

func TestTechniqueValuesApplyDefaults(t *testing.T) {
	_, sets, percent, restSeconds, restReps, group := dropSetExercise().techniqueValues()
	if sets != workout.DefaultTechniqueSets || percent != workout.DefaultDropPercent {
		t.Fatalf("drop set defaults = sets %d percent %d", sets, percent)
	}
	if restSeconds != 0 || restReps != 0 || group != 0 {
		t.Fatalf("drop set leaked other parameters: %d %d %d", restSeconds, restReps, group)
	}

	_, sets, percent, restSeconds, restReps, group = restPauseExercise().techniqueValues()
	if sets != workout.DefaultRestPauseSets || restSeconds != workout.DefaultRestPauseSecs || restReps != workout.DefaultRestPauseReps {
		t.Fatalf("rest-pause defaults = sets %d seconds %d reps %d", sets, restSeconds, restReps)
	}
	if percent != 0 || group != 0 {
		t.Fatalf("rest-pause leaked other parameters: %d %d", percent, group)
	}

	_, _, _, _, _, group = ExerciseWorkoutRequest{Technique: workout.TechniqueBiSet, TechniqueGroup: 3}.techniqueValues()
	if group != 3 {
		t.Fatalf("bi-set group = %d", group)
	}
}

func TestTechniqueValuesIgnoreIrrelevantParameters(t *testing.T) {
	exercise := dropSetExercise()
	exercise.RestPauseSeconds = 20
	exercise.RestPauseReps = 4
	exercise.TechniqueGroup = 2
	exercise.TechniqueSets = 4
	exercise.DropPercent = 30

	technique, sets, percent, restSeconds, restReps, group := exercise.techniqueValues()
	if technique != workout.TechniqueDropSet || sets != 4 || percent != 30 {
		t.Fatalf("drop set = %s %d %d", technique, sets, percent)
	}
	if restSeconds != 0 || restReps != 0 || group != 0 {
		t.Fatalf("drop set should clear rest-pause/group: %d %d %d", restSeconds, restReps, group)
	}

	plain := dropSetExercise()
	plain.Technique = workout.TechniqueNone
	plain.RestPauseSeconds = 20
	_, sets, percent, restSeconds, restReps, group = plain.techniqueValues()
	if sets != 0 || percent != 0 || restSeconds != 0 || restReps != 0 || group != 0 {
		t.Fatalf("plain exercise should clear every technique parameter")
	}
}

func TestBuildExerciseWorkout(t *testing.T) {
	exercise := dropSetExercise()
	exercise.TechniqueSets = 2
	exercise.DropPercent = 25

	built := buildExerciseWorkout(exercise, 9, 3)

	if built.WorkoutID != 9 || built.Position != 3 {
		t.Fatalf("workout/position = %d/%d", built.WorkoutID, built.Position)
	}
	if built.Technique != workout.TechniqueDropSet || built.TechniqueSets != 2 || built.DropPercent != 25 {
		t.Fatalf("technique not mapped: %+v", built)
	}
}

// The read endpoints share ResponseDataExercise, so the technique must be
// exported there for GET /workout, GET /workouts and GET /workouts/week.
func TestConvertExerciseToResponseKeepsTechnique(t *testing.T) {
	stored := buildExerciseWorkout(restPauseExercise(), 1, 1)
	response := ConvertExerciseToResponse(stored, "pt_BR")

	if response.Technique != workout.TechniqueRestPause {
		t.Fatalf("technique = %q", response.Technique)
	}
	if response.TechniqueSets != workout.DefaultRestPauseSets ||
		response.RestPauseSeconds != workout.DefaultRestPauseSecs ||
		response.RestPauseReps != workout.DefaultRestPauseReps {
		t.Fatalf("rest-pause parameters not exported: %+v", response)
	}
}
