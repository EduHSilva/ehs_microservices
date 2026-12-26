package library

import (
	"health/schemas/diet"

	"gorm.io/gorm"
)

// MealTemplate is a reusable meal owned by a nutritionist.
type MealTemplate struct {
	gorm.Model
	Name     string             `json:"name" gorm:"size:120;not null"`
	Hour     string             `json:"hour" gorm:"type:text"`
	AuthorID string             `json:"author_id" gorm:"type:uuid;not null;index"`
	Foods    []MealTemplateFood `json:"foods" gorm:"foreignKey:TemplateID"`
}

// MealTemplateFood mimics meal_foods inside a template, keeping the chosen
// order so applying reproduces the food sequence.
type MealTemplateFood struct {
	gorm.Model
	TemplateID  uint      `json:"template_id" gorm:"not null;index"`
	FoodID      uint      `json:"food_id" gorm:"not null;index"`
	Food        diet.Food `json:"-" gorm:"foreignKey:FoodID"`
	Quantity    int       `json:"quantity"`
	Observation string    `json:"observation" gorm:"type:text"`
	Position    int       `json:"position" gorm:"not null;default:0"`
}
