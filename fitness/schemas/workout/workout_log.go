package workout

import (
	"time"

	"gorm.io/datatypes"
	"gorm.io/gorm"
)

// WorkoutLog is the daily record of a completed workout. There is at most one
// row per student per day (idempotent upsert), so repeating the completion on
// the same day updates that row instead of creating a new session row.
// It complements, and does not replace, the daily tracking in config.History.
type WorkoutLog struct {
	gorm.Model
	StudentID string         `gorm:"type:uuid;not null;uniqueIndex:idx_workout_logs_student_date,where:deleted_at IS NULL" json:"student_id"`
	EventDate datatypes.Date `gorm:"type:date;not null;uniqueIndex:idx_workout_logs_student_date,where:deleted_at IS NULL" json:"event_date"`
	// WorkoutID points to the plan that was executed; WorkoutName keeps the
	// label readable even after the plan is edited or removed.
	WorkoutID     uint       `gorm:"index" json:"workout_id"`
	WorkoutName   string     `json:"workout_name"`
	CompletedAt   *time.Time `json:"completed_at"`
	CardioMinutes float64    `json:"cardio_minutes"`
	Notes         string     `gorm:"size:500" json:"notes"`
	AuthorID      string     `gorm:"type:uuid;not null" json:"author_id"`
}

// LoadChange is append-only: a row is created only when the effective load of
// an exercise changes, deduplicated against the last known value (previous
// change or the prescribed load in the plan). Repeating the same value never
// creates a new row.
type LoadChange struct {
	ID         uint           `gorm:"primaryKey" json:"id"`
	CreatedAt  time.Time      `json:"created_at"`
	StudentID  string         `gorm:"type:uuid;not null;index:idx_load_changes_lookup,priority:1" json:"student_id"`
	WorkoutID  uint           `gorm:"not null;index:idx_load_changes_lookup,priority:2" json:"workout_id"`
	ExerciseID uint           `gorm:"not null;index:idx_load_changes_lookup,priority:3" json:"exercise_id"`
	Load       float64        `json:"load"`
	EventDate  datatypes.Date `gorm:"type:date;not null;index" json:"event_date"`
	AuthorID   string         `gorm:"type:uuid;not null" json:"author_id"`
}
