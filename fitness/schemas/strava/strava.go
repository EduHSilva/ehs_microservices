package strava

import (
	"time"

	"gorm.io/datatypes"
	"gorm.io/gorm"
)

// StravaConnection stores the OAuth tokens of one user. Tokens are always
// stored encrypted (AES-256-GCM) and never serialized to responses/logs.
type StravaConnection struct {
	gorm.Model
	UserID           string     `gorm:"type:uuid;not null;uniqueIndex" json:"-"`
	AthleteID        int64      `gorm:"not null" json:"athleteId"`
	AthleteFirstName string     `gorm:"size:255" json:"athleteFirstName"`
	AthleteLastName  string     `gorm:"size:255" json:"athleteLastName"`
	AccessToken      string     `gorm:"type:text;not null" json:"-"`
	RefreshToken     string     `gorm:"type:text;not null" json:"-"`
	TokenExpiresAt   time.Time  `gorm:"not null" json:"tokenExpiresAt"`
	Scope            string     `gorm:"size:255" json:"scope"`
	ConnectedAt      time.Time  `gorm:"not null" json:"connectedAt"`
	LastSyncedAt     *time.Time `json:"lastSyncedAt"`
}

// StravaOauthState is a single-use OAuth state bound to the user that started
// the connect flow. Rows are deleted when consumed.
type StravaOauthState struct {
	State     string    `gorm:"primaryKey;size:64"`
	UserID    string    `gorm:"type:uuid;not null;index"`
	ExpiresAt time.Time `gorm:"not null"`
	CreatedAt time.Time
}

// StravaActivity is a cardio activity imported from Strava. The pair
// (user_id, strava_activity_id) is unique so repeated syncs never double count.
type StravaActivity struct {
	gorm.Model
	UserID           string         `gorm:"type:uuid;not null;uniqueIndex:idx_strava_activities_user_activity" json:"-"`
	StravaActivityID int64          `gorm:"not null;uniqueIndex:idx_strava_activities_user_activity" json:"stravaActivityId"`
	ActivityType     string         `gorm:"size:60;not null" json:"activityType"`
	Name             string         `gorm:"size:255" json:"name"`
	ActivityDate     datatypes.Date `gorm:"type:date;not null;index:idx_strava_activities_user_date" json:"activityDate"`
	Minutes          float64        `gorm:"type:numeric(8,2);not null" json:"minutes"`
}
