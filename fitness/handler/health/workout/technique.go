package workout

import (
	"fmt"

	"health/helper"
	"health/schemas/workout"
)

// supportedTechnique tells whether the value is a technique the API accepts.
func supportedTechnique(technique string) bool {
	switch technique {
	case workout.TechniqueNone, workout.TechniqueDropSet, workout.TechniqueRestPause, workout.TechniqueBiSet:
		return true
	default:
		return false
	}
}

// ValidateWorkoutTechniques checks the advanced-technique prescription of a
// workout. Cardio never receives a technique and a bi-set always pairs exactly
// two sets/reps exercises of the same workout, grouped by TechniqueGroup.
func ValidateWorkoutTechniques(exercises []ExerciseWorkoutRequest) error {
	groups := make(map[int]int)

	for i, exercise := range exercises {
		label := fmt.Sprintf("exercises[%d]", i)
		if !supportedTechnique(exercise.Technique) {
			return helper.ErrParamIsRequired(label+".technique", "drop_set, rest_pause or bi_set")
		}
		if exercise.DurationSeconds > 0 && exercise.Technique != workout.TechniqueNone {
			return fmt.Errorf("%s.technique: cardio does not accept advanced techniques", label)
		}
		if exercise.TechniqueGroup != 0 && (exercise.TechniqueGroup < 1 || exercise.TechniqueGroup > workout.MaxTechniqueGroup) {
			return helper.ErrParamIsRequired(label+".technique_group", "value between 1 and 99")
		}

		switch exercise.Technique {
		case workout.TechniqueDropSet:
			if exercise.TechniqueSets != 0 && (exercise.TechniqueSets < workout.MinTechniqueSets || exercise.TechniqueSets > workout.MaxTechniqueSets) {
				return helper.ErrParamIsRequired(label+".technique_sets", "value between 1 and 5")
			}
			if exercise.DropPercent != 0 && (exercise.DropPercent < workout.MinDropPercent || exercise.DropPercent > workout.MaxDropPercent) {
				return helper.ErrParamIsRequired(label+".drop_percent", "value between 5 and 50")
			}
		case workout.TechniqueRestPause:
			if exercise.TechniqueSets != 0 && (exercise.TechniqueSets < workout.MinTechniqueSets || exercise.TechniqueSets > workout.MaxTechniqueSets) {
				return helper.ErrParamIsRequired(label+".technique_sets", "value between 1 and 5")
			}
			if exercise.RestPauseSeconds != 0 && (exercise.RestPauseSeconds < workout.MinRestPauseSeconds || exercise.RestPauseSeconds > workout.MaxRestPauseSeconds) {
				return helper.ErrParamIsRequired(label+".rest_pause_seconds", "value between 5 and 60")
			}
			if exercise.RestPauseReps != 0 && (exercise.RestPauseReps < workout.MinRestPauseReps || exercise.RestPauseReps > workout.MaxRestPauseReps) {
				return helper.ErrParamIsRequired(label+".rest_pause_reps", "value between 1 and 30")
			}
		case workout.TechniqueBiSet:
			if exercise.TechniqueGroup == 0 {
				return helper.ErrParamIsRequired(label+".technique_group", "integer")
			}
			groups[exercise.TechniqueGroup]++
		}
	}

	for group, count := range groups {
		if count != 2 {
			return fmt.Errorf("technique_group %d: a bi-set needs exactly two exercises", group)
		}
	}

	return nil
}

// techniqueValues normalizes the technique prescription of one exercise:
// parameters that do not belong to the chosen technique are zeroed and the
// optional values fall back to the documented defaults.
func (r ExerciseWorkoutRequest) techniqueValues() (technique string, sets, dropPercent, restPauseSeconds, restPauseReps, group int) {
	switch r.Technique {
	case workout.TechniqueDropSet:
		sets = r.TechniqueSets
		if sets == 0 {
			sets = workout.DefaultTechniqueSets
		}
		dropPercent = r.DropPercent
		if dropPercent == 0 {
			dropPercent = workout.DefaultDropPercent
		}
		return workout.TechniqueDropSet, sets, dropPercent, 0, 0, 0
	case workout.TechniqueRestPause:
		sets = r.TechniqueSets
		if sets == 0 {
			sets = workout.DefaultRestPauseSets
		}
		restPauseSeconds = r.RestPauseSeconds
		if restPauseSeconds == 0 {
			restPauseSeconds = workout.DefaultRestPauseSecs
		}
		restPauseReps = r.RestPauseReps
		if restPauseReps == 0 {
			restPauseReps = workout.DefaultRestPauseReps
		}
		return workout.TechniqueRestPause, sets, 0, restPauseSeconds, restPauseReps, 0
	case workout.TechniqueBiSet:
		return workout.TechniqueBiSet, 0, 0, 0, 0, r.TechniqueGroup
	default:
		return workout.TechniqueNone, 0, 0, 0, 0, 0
	}
}

// BuildExerciseWorkout exposes buildExerciseWorkout so other handlers (library
// templates) apply the same technique defaults and field mapping.
func BuildExerciseWorkout(request ExerciseWorkoutRequest, workoutID uint, position int) workout.ExerciseWorkout {
	return buildExerciseWorkout(request, workoutID, position)
}

// buildExerciseWorkout converts the request into the stored row, applying the
// technique defaults and preserving the plan order.
func buildExerciseWorkout(request ExerciseWorkoutRequest, workoutID uint, position int) workout.ExerciseWorkout {
	technique, sets, dropPercent, restPauseSeconds, restPauseReps, group := request.techniqueValues()
	return workout.ExerciseWorkout{
		WorkoutID:        workoutID,
		ExerciseID:       request.ExerciseID,
		Series:           request.Series,
		Load:             request.Load,
		RestSeconds:      request.RestSeconds,
		Repetitions:      request.Repetitions,
		DurationSeconds:  request.DurationSeconds,
		Notes:            request.Notes,
		Position:         position,
		Technique:        technique,
		TechniqueSets:    sets,
		DropPercent:      dropPercent,
		RestPauseSeconds: restPauseSeconds,
		RestPauseReps:    restPauseReps,
		TechniqueGroup:   group,
	}
}
