package plan

import (
	"fmt"
	"strings"
	"time"
	"unicode/utf8"

	"health/helper"

	"gorm.io/datatypes"
	"gorm.io/gorm"
)

const (
	// DateLayout is the date format used by the API (date only, no time zone).
	DateLayout = "2006-01-02"

	// MaxDurationWeeks limits a plan to a realistic macrocycle.
	MaxDurationWeeks = 104
	// MaxPhaseWeeks keeps a single phase inside the mesocycle range.
	MaxPhaseWeeks = 52
	// MaxPhases caps the sequential phases of one plan.
	MaxPhases = 12

	// MinLoadAdjustmentPercent and MaxLoadAdjustmentPercent bound the load
	// adjustment applied by the client while executing the phase workouts.
	MinLoadAdjustmentPercent = -60
	MaxLoadAdjustmentPercent = 50
)

// PhaseType is the periodization block of a plan. Sequential phases start as
// adaptation, move to progressive load and may close with a deload.
type PhaseType string

const (
	PhaseAdaptation  PhaseType = "ADAPTATION"
	PhaseProgression PhaseType = "PROGRESSION"
	PhaseDeload      PhaseType = "DELOAD"
)

func ParsePhaseType(value string) (PhaseType, bool) {
	parsed := PhaseType(strings.ToUpper(strings.TrimSpace(value)))
	if parsed.Valid() {
		return parsed, true
	}
	return "", false
}

func (t PhaseType) Valid() bool {
	return t == PhaseAdaptation || t == PhaseProgression || t == PhaseDeload
}

// Status is the plan lifecycle. A student has at most one ACTIVE plan; DRAFT
// plans are kept for review and ENDED plans stay as history.
type Status string

const (
	StatusDraft  Status = "DRAFT"
	StatusActive Status = "ACTIVE"
	StatusEnded  Status = "ENDED"
)

func (s Status) Valid() bool {
	return s == StatusDraft || s == StatusActive || s == StatusEnded
}

// TrainingPlan is the macrocycle owned by the student (student_id) and last
// written by author_id, following the ownership rule of the domain.
type TrainingPlan struct {
	gorm.Model
	Name          string              `gorm:"size:120;not null" json:"name"`
	StudentID     string              `gorm:"type:uuid;not null;index;uniqueIndex:idx_training_plans_student_active,where:status = 'ACTIVE' AND deleted_at IS NULL" json:"student_id"`
	AuthorID      string              `gorm:"type:uuid;not null" json:"author_id"`
	StartDate     datatypes.Date      `gorm:"type:date;not null" json:"start_date"`
	DurationWeeks int                 `gorm:"not null" json:"duration_weeks"`
	Status        Status              `gorm:"type:varchar(12);not null;index;uniqueIndex:idx_training_plans_student_active,where:status = 'ACTIVE' AND deleted_at IS NULL" json:"status"`
	EndedAt       *time.Time          `json:"ended_at"`
	Phases        []TrainingPlanPhase `gorm:"foreignKey:PlanID" json:"phases"`
}

// TrainingPlanPhase is a sequential period of the plan. Workouts are reused
// from the student's library instead of being duplicated per phase.
type TrainingPlanPhase struct {
	gorm.Model
	PlanID                uint                       `gorm:"not null;index" json:"plan_id"`
	Type                  PhaseType                  `gorm:"type:varchar(20);not null" json:"type"`
	Position              int                        `gorm:"not null" json:"position"`
	DurationWeeks         int                        `gorm:"not null" json:"duration_weeks"`
	LoadAdjustmentPercent int                        `gorm:"not null;default:0" json:"load_adjustment_percent"`
	Notes                 string                     `gorm:"size:255" json:"notes"`
	Workouts              []TrainingPlanPhaseWorkout `gorm:"foreignKey:PhaseID" json:"workouts"`
}

// TrainingPlanPhaseWorkout links an existing workout to a phase.
type TrainingPlanPhaseWorkout struct {
	gorm.Model
	PhaseID   uint `gorm:"not null;index" json:"phase_id"`
	WorkoutID uint `gorm:"not null;index" json:"workout_id"`
}

// PhaseRequest is a phase sent by the client.
type PhaseRequest struct {
	Type                  string `json:"type"`
	DurationWeeks         int    `json:"duration_weeks"`
	LoadAdjustmentPercent int    `json:"load_adjustment_percent"`
	Notes                 string `json:"notes"`
	WorkoutIDs            []uint `json:"workout_ids"`
}

func (r PhaseRequest) PhaseType() (PhaseType, bool) {
	return ParsePhaseType(r.Type)
}

// SavePlanRequest creates or replaces a plan. Status changes go through the
// activate endpoint.
type SavePlanRequest struct {
	Name          string         `json:"name"`
	StudentID     string         `json:"student_id"`
	StartDate     string         `json:"start_date"`
	DurationWeeks int            `json:"duration_weeks"`
	Phases        []PhaseRequest `json:"phases"`
}

// Validate checks the phase chain: sequential weeks must add up to the plan
// duration and the load adjustment must match the phase type.
func (r SavePlanRequest) Validate() error {
	name := strings.TrimSpace(r.Name)
	if name == "" {
		return helper.ErrParamIsRequired("name", "string")
	}
	if utf8.RuneCountInString(name) > 120 {
		return fmt.Errorf("name deve ter no máximo 120 caracteres")
	}

	if _, err := ParseDate(r.StartDate); err != nil {
		return err
	}

	if r.DurationWeeks < 1 || r.DurationWeeks > MaxDurationWeeks {
		return fmt.Errorf("duration_weeks deve estar entre 1 e %d", MaxDurationWeeks)
	}
	if len(r.Phases) == 0 {
		return helper.ErrParamIsRequired("phases", "fase")
	}
	if len(r.Phases) > MaxPhases {
		return fmt.Errorf("phases deve ter no máximo %d fases", MaxPhases)
	}

	totalWeeks := 0
	for i, phase := range r.Phases {
		position := i + 1
		phaseType, ok := phase.PhaseType()
		if !ok {
			return fmt.Errorf("phases[%d].type inválido: use ADAPTATION, PROGRESSION ou DELOAD", i)
		}
		if phase.DurationWeeks < 1 || phase.DurationWeeks > MaxPhaseWeeks {
			return fmt.Errorf("phases[%d].duration_weeks deve estar entre 1 e %d", i, MaxPhaseWeeks)
		}
		if phase.LoadAdjustmentPercent < MinLoadAdjustmentPercent || phase.LoadAdjustmentPercent > MaxLoadAdjustmentPercent {
			return fmt.Errorf("phases[%d].load_adjustment_percent deve estar entre %d e %d", i, MinLoadAdjustmentPercent, MaxLoadAdjustmentPercent)
		}
		if phaseType == PhaseDeload && phase.LoadAdjustmentPercent >= 0 {
			return fmt.Errorf("phases[%d] (%dª fase) é deload: load_adjustment_percent deve ser negativo", i, position)
		}
		if phaseType != PhaseDeload && phase.LoadAdjustmentPercent < 0 {
			return fmt.Errorf("phases[%d] (%dª fase) não é deload: load_adjustment_percent não pode ser negativo", i, position)
		}
		if utf8.RuneCountInString(phase.Notes) > 255 {
			return fmt.Errorf("phases[%d].notes deve ter no máximo 255 caracteres", i)
		}
		if len(phase.WorkoutIDs) > 50 {
			return fmt.Errorf("phases[%d].workout_ids deve ter no máximo 50 treinos", i)
		}

		seen := make(map[uint]bool, len(phase.WorkoutIDs))
		for _, workoutID := range phase.WorkoutIDs {
			if workoutID == 0 {
				return fmt.Errorf("phases[%d].workout_ids contém um id inválido", i)
			}
			if seen[workoutID] {
				return fmt.Errorf("phases[%d].workout_ids repete o treino %d", i, workoutID)
			}
			seen[workoutID] = true
		}

		totalWeeks += phase.DurationWeeks
	}

	if totalWeeks != r.DurationWeeks {
		return fmt.Errorf("a soma das fases (%d semanas) deve ser igual a duration_weeks (%d semanas)", totalWeeks, r.DurationWeeks)
	}
	return nil
}

// ParseDate reads a date-only value (YYYY-MM-DD) as UTC midnight, matching the
// Postgres date column.
func ParseDate(value string) (time.Time, error) {
	trimmed := strings.TrimSpace(value)
	if trimmed == "" {
		return time.Time{}, helper.ErrParamIsRequired("start_date", "date (YYYY-MM-DD)")
	}
	parsed, err := time.Parse(DateLayout, trimmed)
	if err != nil {
		return time.Time{}, fmt.Errorf("start_date inválida: use YYYY-MM-DD")
	}
	return parsed, nil
}

// FormatDate renders the date column as YYYY-MM-DD.
func FormatDate(value time.Time) string {
	return value.Format(DateLayout)
}

// EndDate is the inclusive last day of the plan.
func (p *TrainingPlan) EndDate() time.Time {
	start := time.Time(p.StartDate)
	return start.AddDate(0, 0, p.DurationWeeks*7-1)
}

// CurrentWeek is the 1-based week of an ACTIVE plan, 0 before the start, after
// the end or when the plan is not active.
func (p *TrainingPlan) CurrentWeek(now time.Time) int {
	if p.Status != StatusActive {
		return 0
	}
	start := dateOnly(time.Time(p.StartDate))
	today := dateOnly(now)
	days := int(today.Sub(start).Hours() / 24)
	if days < 0 || days >= p.DurationWeeks*7 {
		return 0
	}
	return days/7 + 1
}

// PhaseRange returns the inclusive first/last day of a phase positioned
// `weeksBefore` weeks after the plan start.
func PhaseRange(planStart time.Time, weeksBefore, durationWeeks int) (time.Time, time.Time) {
	start := dateOnly(planStart).AddDate(0, 0, weeksBefore*7)
	return start, start.AddDate(0, 0, durationWeeks*7-1)
}

func dateOnly(value time.Time) time.Time {
	return time.Date(value.Year(), value.Month(), value.Day(), 0, 0, 0, 0, time.UTC)
}
