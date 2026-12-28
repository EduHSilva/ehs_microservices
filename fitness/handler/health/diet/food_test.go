package diet

import (
	"testing"

	"health/schemas/diet"
)

func TestValidateFoodRequest(t *testing.T) {
	valid := SaveFoodRequest{Name: "Panqueca da vovó", Calories: 220.5, Protein: 8, Carbs: 30, Fat: 7, Fiber: 2}

	if got := validateFoodRequest(valid); got != "" {
		t.Fatalf("pedido válido rejeitado: %s", got)
	}
	if got := validateFoodRequest(SaveFoodRequest{Name: "   "}); got != "invalidFoodName" {
		t.Fatalf("nome vazio deveria falhar, veio %q", got)
	}
	longName := ""
	for range 121 {
		longName += "a"
	}
	if got := validateFoodRequest(SaveFoodRequest{Name: longName}); got != "invalidFoodName" {
		t.Fatalf("nome longo deveria falhar, veio %q", got)
	}

	invalidValues := []SaveFoodRequest{
		{Name: "X", Calories: -1},
		{Name: "X", Protein: -0.01},
		{Name: "X", Carbs: 10000},
		{Name: "X", Fat: 999999},
	}
	for _, request := range invalidValues {
		if got := validateFoodRequest(request); got != "invalidFoodValues" {
			t.Errorf("macros inválidos deveriam falhar: %+v -> %q", request, got)
		}
	}
}

func TestRoundFoodMacros(t *testing.T) {
	request := SaveFoodRequest{Calories: 123.456, Protein: 10.005, Carbs: 1.004, Fat: 2.999, Fiber: 0.555}
	roundFoodMacros(&request)
	if request.Calories != 123.46 || request.Protein != 10.01 || request.Carbs != 1 ||
		request.Fat != 3 || request.Fiber != 0.56 {
		t.Fatalf("arredondamento inesperado: %+v", request)
	}
}

func TestConvertFoodMarksCustomOnlyForAuthoredFoods(t *testing.T) {
	global := ConvertFoodsToResponse(&diet.Food{Name: "Arroz"})
	if global.Custom {
		t.Fatal("alimento do catálogo global não pode ser marcado como custom")
	}

	author := "user-1"
	custom := ConvertFoodsToResponse(&diet.Food{Code: "user-123", Name: "Panqueca", AuthorID: &author})
	if !custom.Custom {
		t.Fatal("alimento próprio deve ser marcado como custom")
	}
	if custom.Code != "user-123" {
		t.Fatalf("alimento próprio deve expor o code, veio %q", custom.Code)
	}
}
