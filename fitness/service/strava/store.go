package strava

import (
	"context"
	"errors"
	"sort"
	"time"

	configschema "health/schemas/config"
	stravaschema "health/schemas/strava"

	"gorm.io/datatypes"
	"gorm.io/gorm"
)

type gormStore struct {
	db *gorm.DB
}

func NewStore(db *gorm.DB) Store {
	return &gormStore{db: db}
}

func (s *gormStore) SaveState(ctx context.Context, state stravaschema.StravaOauthState) error {
	return s.db.WithContext(ctx).Transaction(func(tx *gorm.DB) error {
		// Opportunistic cleanup of expired states.
		if err := tx.Where("expires_at <= ?", state.CreatedAt).Delete(&stravaschema.StravaOauthState{}).Error; err != nil {
			return err
		}
		return tx.Create(&state).Error
	})
}

func (s *gormStore) ConsumeState(ctx context.Context, value string, now time.Time) (stravaschema.StravaOauthState, bool, error) {
	var state stravaschema.StravaOauthState
	consumed := false
	err := s.db.WithContext(ctx).Transaction(func(tx *gorm.DB) error {
		result := tx.Where("state = ?", value).First(&state)
		if errors.Is(result.Error, gorm.ErrRecordNotFound) {
			return nil
		}
		if result.Error != nil {
			return result.Error
		}
		deleted := tx.Where("state = ?", value).Delete(&stravaschema.StravaOauthState{})
		if deleted.Error != nil {
			return deleted.Error
		}
		if deleted.RowsAffected == 0 {
			return nil
		}
		consumed = !now.After(state.ExpiresAt)
		return nil
	})
	if err != nil {
		return stravaschema.StravaOauthState{}, false, err
	}
	if !consumed {
		return stravaschema.StravaOauthState{}, false, nil
	}
	return state, true, nil
}

func (s *gormStore) GetConnection(ctx context.Context, userID string) (stravaschema.StravaConnection, bool, error) {
	var connection stravaschema.StravaConnection
	err := s.db.WithContext(ctx).Where("user_id = ?", userID).First(&connection).Error
	if errors.Is(err, gorm.ErrRecordNotFound) {
		return stravaschema.StravaConnection{}, false, nil
	}
	if err != nil {
		return stravaschema.StravaConnection{}, false, err
	}
	return connection, true, nil
}

func (s *gormStore) SaveConnection(ctx context.Context, connection *stravaschema.StravaConnection) error {
	return s.db.WithContext(ctx).Transaction(func(tx *gorm.DB) error {
		if err := tx.Unscoped().Where("user_id = ?", connection.UserID).Delete(&stravaschema.StravaConnection{}).Error; err != nil {
			return err
		}
		record := *connection
		record.ID = 0
		record.CreatedAt = time.Time{}
		record.UpdatedAt = time.Time{}
		record.DeletedAt = gorm.DeletedAt{}
		if err := tx.Create(&record).Error; err != nil {
			return err
		}
		connection.ID = record.ID
		connection.CreatedAt = record.CreatedAt
		connection.UpdatedAt = record.UpdatedAt
		return nil
	})
}

func (s *gormStore) DeleteConnection(ctx context.Context, userID string) error {
	return s.db.WithContext(ctx).Unscoped().
		Where("user_id = ?", userID).
		Delete(&stravaschema.StravaConnection{}).Error
}

func (s *gormStore) ApplySync(ctx context.Context, userID string, records []ActivityRecord) (SyncResult, error) {
	result := SyncResult{DatesAffected: []string{}}
	err := s.db.WithContext(ctx).Transaction(func(tx *gorm.DB) error {
		result = SyncResult{DatesAffected: []string{}}

		for _, record := range records {
			recordDate, parseErr := time.Parse(activityDateLayout, record.ActivityDate)
			if parseErr != nil {
				continue
			}
			var existing stravaschema.StravaActivity
			findErr := tx.Where("user_id = ? AND strava_activity_id = ?", userID, record.StravaActivityID).
				First(&existing).Error
			switch {
			case errors.Is(findErr, gorm.ErrRecordNotFound):
				activity := stravaschema.StravaActivity{
					UserID:           userID,
					StravaActivityID: record.StravaActivityID,
					ActivityType:     record.ActivityType,
					Name:             record.Name,
					ActivityDate:     datatypes.Date(recordDate),
					Minutes:          record.Minutes,
				}
				if err := tx.Create(&activity).Error; err != nil {
					return err
				}
				result.Imported++
			case findErr != nil:
				return findErr
			default:
				changed := existing.ActivityType != record.ActivityType ||
					existing.Name != record.Name ||
					time.Time(existing.ActivityDate).Format(activityDateLayout) != record.ActivityDate ||
					existing.Minutes != record.Minutes
				if changed {
					if err := tx.Model(&existing).Updates(map[string]interface{}{
						"activity_type": record.ActivityType,
						"name":          record.Name,
						"activity_date": datatypes.Date(recordDate),
						"minutes":       record.Minutes,
					}).Error; err != nil {
						return err
					}
					result.Updated++
				}
			}
		}

		var sums []activitySum
		if err := tx.Raw(
			`SELECT to_char(activity_date, 'YYYY-MM-DD') AS activity_date, COALESCE(SUM(minutes), 0) AS total
			   FROM strava_activities
			  WHERE user_id = ? AND deleted_at IS NULL
			  GROUP BY activity_date`, userID).Scan(&sums).Error; err != nil {
			return err
		}

		var previous []dateRow
		if err := tx.Raw(
			`SELECT to_char(event_date, 'YYYY-MM-DD') AS event_date
			   FROM histories
			  WHERE user_id = ? AND deleted_at IS NULL AND strava_cardio <> 0`, userID).Scan(&previous).Error; err != nil {
			return err
		}

		sumsByDate := make(map[string]float64, len(sums))
		total := 0.0
		affected := make(map[string]bool, len(sums)+len(previous))
		for _, sum := range sums {
			value := roundMinutes(sum.Total)
			sumsByDate[sum.ActivityDate] = value
			total += value
			affected[sum.ActivityDate] = true
		}
		for _, row := range previous {
			affected[row.EventDate] = true
		}

		dates := make([]string, 0, len(affected))
		for date := range affected {
			dates = append(dates, date)
		}
		sort.Strings(dates)

		for _, date := range dates {
			eventDate, parseErr := time.Parse(activityDateLayout, date)
			if parseErr != nil {
				return parseErr
			}
			value := sumsByDate[date]
			var history configschema.History
			findErr := tx.Where("user_id = ? AND event_date = ?", userID, date).First(&history).Error
			switch {
			case errors.Is(findErr, gorm.ErrRecordNotFound):
				history = configschema.History{
					UserID:       userID,
					EventDate:    datatypes.Date(eventDate),
					StravaCardio: value,
				}
				if err := tx.Create(&history).Error; err != nil {
					return err
				}
			case findErr != nil:
				return findErr
			default:
				if history.StravaCardio != value {
					if err := tx.Model(&configschema.History{}).
						Where("id = ?", history.ID).
						Update("strava_cardio", value).Error; err != nil {
						return err
					}
				}
			}
		}

		var totalSynced int64
		if err := tx.Model(&stravaschema.StravaActivity{}).
			Where("user_id = ?", userID).
			Count(&totalSynced).Error; err != nil {
			return err
		}

		result.TotalSynced = int(totalSynced)
		result.DatesAffected = dates
		result.TotalStravaCardio = roundMinutes(total)
		return nil
	})
	if err != nil {
		return SyncResult{}, err
	}
	return result, nil
}

func (s *gormStore) Disconnect(ctx context.Context, userID string) error {
	return s.db.WithContext(ctx).Transaction(func(tx *gorm.DB) error {
		if err := tx.Unscoped().Where("user_id = ?", userID).Delete(&stravaschema.StravaConnection{}).Error; err != nil {
			return err
		}
		if err := tx.Unscoped().Where("user_id = ?", userID).Delete(&stravaschema.StravaActivity{}).Error; err != nil {
			return err
		}
		if err := tx.Where("user_id = ?", userID).Delete(&stravaschema.StravaOauthState{}).Error; err != nil {
			return err
		}
		// Cardio falls back to the manual value; the manual column is untouched.
		if err := tx.Model(&configschema.History{}).
			Where("user_id = ?", userID).
			Update("strava_cardio", 0).Error; err != nil {
			return err
		}
		return nil
	})
}

type activitySum struct {
	ActivityDate string  `gorm:"column:activity_date"`
	Total        float64 `gorm:"column:total"`
}

type dateRow struct {
	EventDate string `gorm:"column:event_date"`
}
