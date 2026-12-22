package config

import (
	"gorm.io/datatypes"
	"gorm.io/gorm"
)

type History struct {
	gorm.Model
	UserID    string         `gorm:"type:uuid;not null;index" json:"-"`
	EventDate datatypes.Date `gorm:"type:date;not null;index" json:"eventDate"`
	Creatine  bool           `gorm:"type:bool" json:"creatine"`
	// Cardio is the MANUAL cardio minutes entered by the user.
	Cardio float64 `json:"cardio"`
	// StravaCardio is the cardio minutes imported from Strava for the day.
	StravaCardio float64 `gorm:"not null;default:0" json:"stravaCardio"`
	// Trained marks that the student worked out on this day; it will be derived
	// from real workout logs once those exist.
	Trained bool `gorm:"type:bool" json:"trained"`
}
