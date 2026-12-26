// Package library holds the professional's template library. Templates are
// snapshots: applying one copies the content into regular student workouts or
// meals, so editing/deleting either side never changes the other.
package library

import (
	"health/schemas/workout"

	"gorm.io/gorm"
)

// WorkoutTemplate is a reusable workout owned by a personal trainer.
type WorkoutTemplate struct {
	gorm.Model
	Name      string                    `json:"name" gorm:"size:120;not null"`
	AuthorID  string                    `json:"author_id" gorm:"type:uuid;not null;index"`
	DayOfWeek uint                      `json:"day_of_week" gorm:"not null;default:0;check:day_of_week BETWEEN 0 AND 7"`
	Exercises []WorkoutTemplateExercise `json:"exercises" gorm:"foreignKey:TemplateID"`
}

// WorkoutTemplateExercise mimics exercise_workouts (prescription fields and
// advanced techniques) inside a template.
type WorkoutTemplateExercise struct {
	gorm.Model
	TemplateID       uint             `json:"template_id" gorm:"not null;index"`
	ExerciseID       uint             `json:"exercise_id" gorm:"not null;index"`
	Exercise         workout.Exercise `json:"-" gorm:"foreignKey:ExerciseID"`
	Series           int              `json:"series"`
	Load             float64          `json:"load"`
	RestSeconds      int              `json:"rest_seconds"`
	Repetitions      int              `json:"repetitions"`
	DurationSeconds  uint             `json:"duration_seconds"`
	Notes            string           `json:"notes" gorm:"type:text"`
	Position         int              `json:"position" gorm:"index"`
	Technique        string           `json:"technique" gorm:"size:20;not null;default:''"`
	TechniqueSets    int              `json:"technique_sets" gorm:"not null;default:0"`
	DropPercent      int              `json:"drop_percent" gorm:"not null;default:0"`
	RestPauseSeconds int              `json:"rest_pause_seconds" gorm:"not null;default:0"`
	RestPauseReps    int              `json:"rest_pause_reps" gorm:"not null;default:0"`
	TechniqueGroup   int              `json:"technique_group" gorm:"not null;default:0;index"`
}
