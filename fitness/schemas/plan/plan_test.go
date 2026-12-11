package plan

import (
	"strings"
	"testing"
	"time"

	"gorm.io/datatypes"
)

func validRequest() SavePlanRequest {
	return SavePlanRequest{
		Name:          "Hipertrofia 90 dias",
		StartDate:     "2026-12-15",
		DurationWeeks: 13,
		Phases: []PhaseRequest{
			{Type: "ADAPTATION", DurationWeeks: 4, LoadAdjustmentPercent: 0, WorkoutIDs: []uint{1, 2}},
			{Type: "PROGRESSION", DurationWeeks: 8, LoadAdjustmentPercent: 10, WorkoutIDs: []uint{1, 2}},
			{Type: "DELOAD", DurationWeeks: 1, LoadAdjustmentPercent: -30, WorkoutIDs: []uint{2}},
		},
	}
}

func TestValidateAcceptsSequentialPhases(t *testing.T) {
	if err := validRequest().Validate(); err != nil {
		t.Fatalf("esperava plano válido, veio %v", err)
	}
}

func TestValidateRejectsMissingFields(t *testing.T) {
	request := validRequest()
	request.Name = "   "
	if err := request.Validate(); err == nil || !strings.Contains(err.Error(), "name") {
		t.Fatalf("esperava erro de name, veio %v", err)
	}

	request = validRequest()
	request.StartDate = "15/12/2026"
	if err := request.Validate(); err == nil || !strings.Contains(err.Error(), "start_date") {
		t.Fatalf("esperava erro de start_date, veio %v", err)
	}

	request = validRequest()
	request.Phases = nil
	if err := request.Validate(); err == nil || !strings.Contains(err.Error(), "phases") {
		t.Fatalf("esperava erro de phases, veio %v", err)
	}
}

func TestValidateRequiresPhasesToMatchDuration(t *testing.T) {
	request := validRequest()
	request.DurationWeeks = 12
	err := request.Validate()
	if err == nil || !strings.Contains(err.Error(), "13 semanas") || !strings.Contains(err.Error(), "12 semanas") {
		t.Fatalf("esperava erro de soma das fases, veio %v", err)
	}
}

func TestValidateChecksLoadAdjustmentByType(t *testing.T) {
	request := validRequest()
	request.Phases[2].LoadAdjustmentPercent = 10
	if err := request.Validate(); err == nil || !strings.Contains(err.Error(), "deload") {
		t.Fatalf("esperava erro de deload positivo, veio %v", err)
	}

	request = validRequest()
	request.Phases[1].LoadAdjustmentPercent = -10
	if err := request.Validate(); err == nil || !strings.Contains(err.Error(), "não é deload") {
		t.Fatalf("esperava erro de progressão negativa, veio %v", err)
	}

	request = validRequest()
	request.Phases[2].LoadAdjustmentPercent = -90
	if err := request.Validate(); err == nil || !strings.Contains(err.Error(), "load_adjustment_percent") {
		t.Fatalf("esperava erro de faixa de carga, veio %v", err)
	}
}

func TestValidateRejectsUnknownTypeAndDuplicateWorkout(t *testing.T) {
	request := validRequest()
	request.Phases[0].Type = "PEAK"
	if err := request.Validate(); err == nil || !strings.Contains(err.Error(), "type") {
		t.Fatalf("esperava erro de tipo, veio %v", err)
	}

	request = validRequest()
	request.Phases[0].WorkoutIDs = []uint{1, 1}
	if err := request.Validate(); err == nil || !strings.Contains(err.Error(), "repete") {
		t.Fatalf("esperava erro de treino repetido, veio %v", err)
	}
}

func TestPlanTimeline(t *testing.T) {
	start, err := ParseDate("2026-12-15")
	if err != nil {
		t.Fatalf("data válida recusada: %v", err)
	}
	plan := TrainingPlan{
		StartDate:     datatypes.Date(start),
		DurationWeeks: 13,
		Status:        StatusActive,
	}

	if got := FormatDate(plan.EndDate()); got != "2027-03-15" {
		t.Fatalf("fim do plano = %s, esperava 2027-03-15", got)
	}

	firstStart, firstEnd := PhaseRange(start, 0, 4)
	if FormatDate(firstStart) != "2026-12-15" || FormatDate(firstEnd) != "2027-01-11" {
		t.Fatalf("primeira fase = %s..%s", FormatDate(firstStart), FormatDate(firstEnd))
	}
	deloadStart, deloadEnd := PhaseRange(start, 12, 1)
	if FormatDate(deloadStart) != "2027-03-09" || FormatDate(deloadEnd) != "2027-03-15" {
		t.Fatalf("deload = %s..%s", FormatDate(deloadStart), FormatDate(deloadEnd))
	}

	cases := []struct {
		now  string
		want int
	}{
		{"2026-12-14", 0},
		{"2026-12-15", 1},
		{"2027-01-11", 4},
		{"2027-01-12", 5},
		{"2027-03-15", 13},
		{"2027-03-16", 0},
	}
	for _, item := range cases {
		now, _ := ParseDate(item.now)
		if got := plan.CurrentWeek(now); got != item.want {
			t.Errorf("CurrentWeek(%s) = %d, esperava %d", item.now, got, item.want)
		}
	}

	plan.Status = StatusDraft
	if got := plan.CurrentWeek(start.AddDate(0, 0, 3)); got != 0 {
		t.Errorf("rascunho não deve ter semana atual, veio %d", got)
	}
}

func TestParseDateDefaultsToRequiredError(t *testing.T) {
	if _, err := ParseDate(""); err == nil || !strings.Contains(err.Error(), "start_date") {
		t.Fatalf("esperava erro de start_date obrigatória, veio %v", err)
	}
	if _, err := ParseDate("2026-02-30"); err == nil {
		t.Fatal("data impossível deveria falhar")
	}
	if date, err := ParseDate(" 2026-12-15 "); err != nil || !date.Equal(time.Date(2026, 12, 15, 0, 0, 0, 0, time.UTC)) {
		t.Fatalf("esperava 2026-12-15 UTC, veio %v (%v)", date, err)
	}
}
