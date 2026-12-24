package diet

import (
	"health/schemas/diet"

	"gorm.io/gorm"
)

// withMealFoods carrega os itens e o alimento referenciado. O alimento é
// buscado sem o filtro de exclusão lógica para que refeições históricas
// continuem exibindo alimentos removidos da biblioteca do usuário.
func withMealFoods(query *gorm.DB) *gorm.DB {
	return query.Preload("Foods").
		Preload("Foods.Food", func(db *gorm.DB) *gorm.DB {
			return db.Unscoped()
		})
}

// validateMealFoods exige que todo food_id existente no payload seja do
// catálogo global ou da biblioteca de quem está salvando a refeição. Em
// edição, alimentos já presentes na refeição seguem aceitos para não quebrar
// refeições montadas por outro usuário (ex.: aluno com alimento próprio).
func validateMealFoods(callerID string, foods []FoodRequest, allowedExisting map[uint]bool) (bool, error) {
	ids := make([]uint, 0, len(foods))
	seen := make(map[uint]bool, len(foods))
	for _, food := range foods {
		if seen[food.FoodID] {
			continue
		}
		seen[food.FoodID] = true
		ids = append(ids, food.FoodID)
	}

	visible := make([]uint, 0, len(ids))
	if len(ids) > 0 {
		if err := db.Model(&diet.Food{}).
			Where("id IN ? AND (author_id IS NULL OR author_id = ?)", ids, callerID).
			Pluck("id", &visible).Error; err != nil {
			return false, err
		}
	}

	allowed := make(map[uint]bool, len(visible))
	for _, id := range visible {
		allowed[id] = true
	}
	for id := range allowedExisting {
		allowed[id] = true
	}
	for _, id := range ids {
		if !allowed[id] {
			return false, nil
		}
	}
	return true, nil
}

func existingMealFoodIDs(mealID uint) (map[uint]bool, error) {
	ids := make([]uint, 0)
	if err := db.Model(&diet.MealFood{}).Where("meal_id = ?", mealID).Pluck("meal_food", &ids).Error; err != nil {
		return nil, err
	}
	existing := make(map[uint]bool, len(ids))
	for _, id := range ids {
		existing[id] = true
	}
	return existing, nil
}
