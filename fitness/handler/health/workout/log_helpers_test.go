package workout

import (
	"strings"
	"testing"
	"time"

	"health/schemas/workout"
)

func TestParseLogDate(t *testing.T) {
	now := time.Date(2026, 12, 10, 15, 30, 0, 0, time.UTC)

	got, err := parseLogDate("", now)
	if err != nil {
		t.Fatalf("data vazia deveria virar hoje: %v", err)
	}
	if got.Format(logDateLayout) != "2026-12-10" {
		t.Fatalf("esperava hoje, veio %s", got.Format(logDateLayout))
	}

	got, err = parseLogDate(" 2026-11-02 ", now)
	if err != nil {
		t.Fatalf("data válida rejeitada: %v", err)
	}
	if got.Format(logDateLayout) != "2026-11-02" {
		t.Fatalf("esperava 2026-11-02, veio %s", got.Format(logDateLayout))
	}

	if _, err := parseLogDate("02/11/2026", now); err == nil {
		t.Fatal("formato inválido deveria falhar")
	}
	if _, err := parseLogDate("2026-13-01", now); err == nil {
		t.Fatal("mês inválido deveria falhar")
	}
}

func TestFutureLogDate(t *testing.T) {
	now := time.Date(2026, 12, 10, 15, 30, 0, 0, time.UTC)
	today := time.Date(2026, 12, 10, 0, 0, 0, 0, time.UTC)
	tomorrow := today.AddDate(0, 0, 1)

	if futureLogDate(today, now) {
		t.Fatal("hoje não é futuro")
	}
	if !futureLogDate(tomorrow, now) {
		t.Fatal("amanhã é futuro")
	}
}

func TestParseLogRange(t *testing.T) {
	from, to, err := parseLogRange("2026-01-01", "2026-01-31")
	if err != nil {
		t.Fatalf("intervalo válido rejeitado: %v", err)
	}
	if from.Format(logDateLayout) != "2026-01-01" || to.Format(logDateLayout) != "2026-01-31" {
		t.Fatalf("intervalo lido errado: %s..%s", from.Format(logDateLayout), to.Format(logDateLayout))
	}

	cases := []struct {
		name string
		from string
		to   string
	}{
		{"sem from", "", "2026-01-31"},
		{"sem to", "2026-01-01", ""},
		{"from inválido", "2026-1-1", "2026-01-31"},
		{"to inválido", "2026-01-01", "31/01/2026"},
		{"ordem invertida", "2026-02-01", "2026-01-01"},
		{"intervalo longo", "2024-01-01", "2026-12-31"},
	}
	for _, test := range cases {
		t.Run(test.name, func(t *testing.T) {
			if _, _, err := parseLogRange(test.from, test.to); err == nil {
				t.Fatalf("esperava erro para %q..%q", test.from, test.to)
			}
		})
	}
}

func TestNormalizeLoad(t *testing.T) {
	cases := map[float64]float64{
		-5:      0,
		0:       0,
		42.5:    42.5,
		42.4999: 42.5,
		42.4449: 42.44,
	}
	for in, want := range cases {
		if got := normalizeLoad(in); got != want {
			t.Fatalf("normalizeLoad(%v) = %v, esperado %v", in, got, want)
		}
	}
}

func TestLoadChanged(t *testing.T) {
	cases := []struct {
		name      string
		lastKnown float64
		next      float64
		want      bool
	}{
		{"mesmo valor", 40, 40, false},
		{"sem carga para sem carga", 0, 0, false},
		{"arredondamento", 40.001, 40, false},
		{"aumento", 40, 42.5, true},
		{"remoção de carga", 40, 0, true},
		{"primeira carga", 0, 20, true},
	}
	for _, test := range cases {
		t.Run(test.name, func(t *testing.T) {
			if got := loadChanged(test.lastKnown, test.next); got != test.want {
				t.Fatalf("loadChanged(%v, %v) = %v, esperado %v", test.lastKnown, test.next, got, test.want)
			}
		})
	}
}

func TestLastKnownLoad(t *testing.T) {
	if got := lastKnownLoad(nil, 30); got != 30 {
		t.Fatalf("sem mudança anterior deve usar a carga do plano, veio %v", got)
	}

	last := &workout.LoadChange{Load: 45}
	if got := lastKnownLoad(last, 30); got != 45 {
		t.Fatalf("com mudança anterior deve usar o último valor, veio %v", got)
	}
}

func TestRequestsValidate(t *testing.T) {
	notes := ""
	cardio := 12.5
	if err := (UpsertWorkoutLogRequest{WorkoutID: 7, CardioMinutes: &cardio, Notes: &notes}).Validate(); err != nil {
		t.Fatalf("payload válido rejeitado: %v", err)
	}
	if err := (UpsertWorkoutLogRequest{WorkoutID: 0}).Validate(); err == nil {
		t.Fatal("workout_id é obrigatório")
	}
	tooMuchCardio := 1441.0
	if err := (UpsertWorkoutLogRequest{WorkoutID: 7, CardioMinutes: &tooMuchCardio}).Validate(); err == nil {
		t.Fatal("cardio acima de 1440 deveria falhar")
	}
	if err := (UpsertWorkoutLogRequest{WorkoutID: 7, Notes: new(strings.Repeat("x", 501))}).Validate(); err == nil {
		t.Fatal("texto acima de 500 caracteres deveria falhar")
	}

	load := 40.0
	if err := (CreateLoadChangeRequest{WorkoutID: 1, ExerciseID: 2, Load: &load}).Validate(); err != nil {
		t.Fatalf("payload válido rejeitado: %v", err)
	}
	if err := (CreateLoadChangeRequest{WorkoutID: 1, ExerciseID: 0, Load: &load}).Validate(); err == nil {
		t.Fatal("exercise_id é obrigatório")
	}
	if err := (CreateLoadChangeRequest{WorkoutID: 1, ExerciseID: 2}).Validate(); err == nil {
		t.Fatal("load é obrigatório")
	}
	invalid := -1.0
	if err := (CreateLoadChangeRequest{WorkoutID: 1, ExerciseID: 2, Load: &invalid}).Validate(); err == nil {
		t.Fatal("carga negativa deveria falhar")
	}
}
