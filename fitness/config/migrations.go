package config

import (
	"gorm.io/gorm"
)

// prepareOwnershipMigration moves the workout/meal ownership from the legacy
// user column to student_id/author_id before AutoMigrate enforces NOT NULL.
// Existing rows keep working: student_id = author_id = old user id.
func prepareOwnershipMigration(db *gorm.DB) error {
	if err := migrateOwnership(db, "workouts", []string{
		`DROP INDEX IF EXISTS idx_workouts_user_day`,
	}); err != nil {
		return err
	}
	if err := migrateOwnership(db, "meals", nil); err != nil {
		return err
	}
	return prepareWorkoutTechniqueMigration(db)
}

// prepareWorkoutTechniqueMigration adds the advanced-technique columns before
// AutoMigrate. Existing exercises get technique = ” (normal sets) instead of
// NULL, so the Go string fields can always be scanned.
func prepareWorkoutTechniqueMigration(db *gorm.DB) error {
	if !db.Migrator().HasTable("exercise_workouts") {
		return nil
	}

	steps := []string{
		`ALTER TABLE exercise_workouts ADD COLUMN IF NOT EXISTS technique varchar(20) NOT NULL DEFAULT ''`,
		`ALTER TABLE exercise_workouts ADD COLUMN IF NOT EXISTS technique_sets integer NOT NULL DEFAULT 0`,
		`ALTER TABLE exercise_workouts ADD COLUMN IF NOT EXISTS drop_percent integer NOT NULL DEFAULT 0`,
		`ALTER TABLE exercise_workouts ADD COLUMN IF NOT EXISTS rest_pause_seconds integer NOT NULL DEFAULT 0`,
		`ALTER TABLE exercise_workouts ADD COLUMN IF NOT EXISTS rest_pause_reps integer NOT NULL DEFAULT 0`,
		`ALTER TABLE exercise_workouts ADD COLUMN IF NOT EXISTS technique_group integer NOT NULL DEFAULT 0`,
	}
	for _, step := range steps {
		if err := db.Exec(step).Error; err != nil {
			return err
		}
	}
	return nil
}

func migrateOwnership(db *gorm.DB, table string, extra []string) error {
	if !db.Migrator().HasTable(table) {
		return nil
	}

	steps := []string{
		`ALTER TABLE ` + table + ` ADD COLUMN IF NOT EXISTS student_id uuid`,
		`ALTER TABLE ` + table + ` ADD COLUMN IF NOT EXISTS author_id uuid`,
	}

	legacy := ""
	switch {
	case db.Migrator().HasColumn(table, "user_id"):
		legacy = "user_id"
	case db.Migrator().HasColumn(table, "user"):
		legacy = `"user"`
	}
	if legacy != "" {
		steps = append(steps,
			`UPDATE `+table+` SET student_id = `+legacy+` WHERE student_id IS NULL`,
			`UPDATE `+table+` SET author_id = `+legacy+` WHERE author_id IS NULL`,
		)
	}

	steps = append(steps, extra...)
	steps = append(steps,
		`ALTER TABLE `+table+` DROP COLUMN IF EXISTS user_id`,
		`ALTER TABLE `+table+` DROP COLUMN IF EXISTS "user"`,
		`ALTER TABLE `+table+` ALTER COLUMN student_id SET NOT NULL`,
		`ALTER TABLE `+table+` ALTER COLUMN author_id SET NOT NULL`,
	)

	for _, step := range steps {
		if err := db.Exec(step).Error; err != nil {
			return err
		}
	}
	return nil
}
