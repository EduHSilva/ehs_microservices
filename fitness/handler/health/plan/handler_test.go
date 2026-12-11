package plan

import (
	"reflect"
	"testing"

	planSchema "health/schemas/plan"
)

func TestBuildPhasesFollowsPayloadOrder(t *testing.T) {
	request := planSchema.SavePlanRequest{
		Phases: []planSchema.PhaseRequest{
			{Type: "adaptation", DurationWeeks: 4, LoadAdjustmentPercent: 0, Notes: "  base ", WorkoutIDs: []uint{2, 1}},
			{Type: "Progression", DurationWeeks: 8, LoadAdjustmentPercent: 10, WorkoutIDs: []uint{1}},
			{Type: "DELOAD", DurationWeeks: 1, LoadAdjustmentPercent: -30},
		},
	}

	phases := buildPhases(request)
	if len(phases) != 3 {
		t.Fatalf("esperava 3 fases, veio %d", len(phases))
	}

	for i, phase := range phases {
		if phase.Position != i+1 {
			t.Errorf("posição da fase %d = %d, esperava %d", i, phase.Position, i+1)
		}
		if phase.PlanID != 0 {
			t.Errorf("a fase só recebe plan_id no handler, veio %d", phase.PlanID)
		}
	}

	if phases[0].Type != planSchema.PhaseAdaptation || phases[1].Type != planSchema.PhaseProgression || phases[2].Type != planSchema.PhaseDeload {
		t.Fatalf("tipos fora de ordem: %v %v %v", phases[0].Type, phases[1].Type, phases[2].Type)
	}
	if phases[0].Notes != "base" {
		t.Errorf("notes deveria ser normalizado, veio %q", phases[0].Notes)
	}
	if got := []uint{phases[0].Workouts[0].WorkoutID, phases[0].Workouts[1].WorkoutID}; !reflect.DeepEqual(got, []uint{2, 1}) {
		t.Errorf("treinos da primeira fase = %v, esperava [2 1]", got)
	}
	if len(phases[2].Workouts) != 0 {
		t.Errorf("fase sem treinos deveria ficar vazia, veio %v", phases[2].Workouts)
	}
}

func TestCollectWorkoutIDsDeduplicates(t *testing.T) {
	request := planSchema.SavePlanRequest{
		Phases: []planSchema.PhaseRequest{
			{WorkoutIDs: []uint{3, 1}},
			{WorkoutIDs: []uint{1, 2}},
			{WorkoutIDs: nil},
		},
	}

	ids := collectWorkoutIDs(request)
	if !reflect.DeepEqual(ids, []uint{3, 1, 2}) {
		t.Fatalf("ids = %v, esperava [3 1 2]", ids)
	}

	if empty := collectWorkoutIDs(planSchema.SavePlanRequest{}); len(empty) != 0 {
		t.Fatalf("plano sem treinos deveria devolver lista vazia, veio %v", empty)
	}
}
