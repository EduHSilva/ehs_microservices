package workout

import "gorm.io/gorm"

// Advanced techniques are prescribed per exercise in a workout, not in the
// global catalog. Existing rows keep an empty technique (normal sets).
const (
	TechniqueNone      = ""
	TechniqueDropSet   = "drop_set"
	TechniqueRestPause = "rest_pause"
	TechniqueBiSet     = "bi_set"

	// Coherent limits shared with the clients.
	MinTechniqueSets     = 1
	MaxTechniqueSets     = 5
	MinDropPercent       = 5
	MaxDropPercent       = 50
	MinRestPauseSeconds  = 5
	MaxRestPauseSeconds  = 60
	MinRestPauseReps     = 1
	MaxRestPauseReps     = 30
	MaxTechniqueGroup    = 99
	DefaultTechniqueSets = 3
	DefaultDropPercent   = 20
	DefaultRestPauseSets = 2
	DefaultRestPauseSecs = 15
	DefaultRestPauseReps = 5
)

type ExerciseWorkout struct {
	gorm.Model
	WorkoutID   uint     `json:"workout_id"`
	ExerciseID  uint     `json:"exercise_id"`
	Exercise    Exercise `json:"exercise"`
	Series      int      `json:"series"`
	Load        float64  `json:"load"`
	RestSeconds int      `json:"rest_seconds"`
	Repetitions int      `json:"repetitions"`
	// DurationSeconds marks a time-based exercise (cardio); 0 means sets/reps.
	DurationSeconds uint   `json:"duration_seconds"`
	Notes           string `json:"notes"`
	// Position keeps the order chosen by the user; 0 is legacy data sorted by id.
	Position int `json:"position" gorm:"index"`
	// Technique is empty for normal sets, or drop_set/rest_pause/bi_set.
	Technique string `json:"technique" gorm:"size:20;not null;default:''"`
	// TechniqueSets is the number of mini-sets of the drop set / rest-pause.
	TechniqueSets int `json:"technique_sets" gorm:"not null;default:0"`
	// DropPercent is the load reduction of each drop set (5-50).
	DropPercent int `json:"drop_percent" gorm:"not null;default:0"`
	// RestPauseSeconds/RestPauseReps describe the short rest and the extra reps.
	RestPauseSeconds int `json:"rest_pause_seconds" gorm:"not null;default:0"`
	RestPauseReps    int `json:"rest_pause_reps" gorm:"not null;default:0"`
	// TechniqueGroup pairs the two exercises of a bi-set (0 = not paired).
	TechniqueGroup int `json:"technique_group" gorm:"not null;default:0;index"`
}
