package plan

import (
	"time"

	planSchema "health/schemas/plan"
	workoutSchema "health/schemas/workout"
)

type ResponsePhaseWorkout struct {
	ID        uint   `json:"id"`
	Name      string `json:"name"`
	DayOfWeek uint   `json:"dayOfWeek"`
}

type ResponsePhase struct {
	ID                    uint                   `json:"id"`
	Type                  planSchema.PhaseType   `json:"type"`
	Position              int                    `json:"position"`
	DurationWeeks         int                    `json:"duration_weeks"`
	LoadAdjustmentPercent int                    `json:"load_adjustment_percent"`
	StartDate             string                 `json:"start_date"`
	EndDate               string                 `json:"end_date"`
	Notes                 string                 `json:"notes"`
	Workouts              []ResponsePhaseWorkout `json:"workouts"`
}

type ResponsePlanData struct {
	ID            uint              `json:"id"`
	Name          string            `json:"name"`
	StudentID     string            `json:"student_id"`
	AuthorID      string            `json:"author_id"`
	StartDate     string            `json:"start_date"`
	EndDate       string            `json:"end_date"`
	DurationWeeks int               `json:"duration_weeks"`
	Status        planSchema.Status `json:"status"`
	CurrentWeek   int               `json:"current_week"`
	EndedAt       *time.Time        `json:"ended_at,omitempty"`
	CreateAt      time.Time         `json:"createAt"`
	UpdateAt      time.Time         `json:"updateAt"`
	Phases        []ResponsePhase   `json:"phases"`
}

type ResponsePlan struct {
	Message string           `json:"message"`
	Data    ResponsePlanData `json:"data"`
}

type ResponsePlans struct {
	Message string             `json:"message"`
	Data    []ResponsePlanData `json:"data"`
}

// ConvertPlan builds the response with the derived dates of the phases and the
// current week, so the web and the app do not need to repeat the calendar math.
func ConvertPlan(item *planSchema.TrainingPlan, workouts map[uint]workoutSchema.Workout, now time.Time) ResponsePlanData {
	start := time.Time(item.StartDate)
	phases := make([]ResponsePhase, 0, len(item.Phases))
	weeksBefore := 0

	for _, phase := range item.Phases {
		phaseStart, phaseEnd := planSchema.PhaseRange(start, weeksBefore, phase.DurationWeeks)
		weeksBefore += phase.DurationWeeks

		linked := make([]ResponsePhaseWorkout, 0, len(phase.Workouts))
		for _, link := range phase.Workouts {
			workout, found := workouts[link.WorkoutID]
			if !found {
				// The workout was deleted after the plan; the phase keeps the
				// remaining workouts instead of exposing a dangling id.
				continue
			}
			linked = append(linked, ResponsePhaseWorkout{
				ID:        workout.ID,
				Name:      workout.Name,
				DayOfWeek: workout.DayOfWeek,
			})
		}

		phases = append(phases, ResponsePhase{
			ID:                    phase.ID,
			Type:                  phase.Type,
			Position:              phase.Position,
			DurationWeeks:         phase.DurationWeeks,
			LoadAdjustmentPercent: phase.LoadAdjustmentPercent,
			StartDate:             planSchema.FormatDate(phaseStart),
			EndDate:               planSchema.FormatDate(phaseEnd),
			Notes:                 phase.Notes,
			Workouts:              linked,
		})
	}

	return ResponsePlanData{
		ID:            item.ID,
		Name:          item.Name,
		StudentID:     item.StudentID,
		AuthorID:      item.AuthorID,
		StartDate:     planSchema.FormatDate(start),
		EndDate:       planSchema.FormatDate(item.EndDate()),
		DurationWeeks: item.DurationWeeks,
		Status:        item.Status,
		CurrentWeek:   item.CurrentWeek(now),
		EndedAt:       item.EndedAt,
		CreateAt:      item.CreatedAt,
		UpdateAt:      item.UpdatedAt,
		Phases:        phases,
	}
}

func ConvertPlans(items []planSchema.TrainingPlan, workouts map[uint]workoutSchema.Workout, now time.Time) []ResponsePlanData {
	responses := make([]ResponsePlanData, 0, len(items))
	for i := range items {
		responses = append(responses, ConvertPlan(&items[i], workouts, now))
	}
	return responses
}
