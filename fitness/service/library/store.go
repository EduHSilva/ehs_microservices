package library

import (
	"context"
	"errors"

	dietSchema "health/schemas/diet"
	librarySchema "health/schemas/library"
	workoutSchema "health/schemas/workout"

	"gorm.io/gorm"
	"gorm.io/gorm/clause"
)

type gormStore struct {
	db *gorm.DB
}

func NewStore(database *gorm.DB) Store {
	return &gormStore{db: database}
}

func preloadWorkoutTemplate(query *gorm.DB) *gorm.DB {
	return query.
		Preload("Exercises", func(db *gorm.DB) *gorm.DB {
			return db.Order("position ASC, id ASC")
		}).
		Preload("Exercises.Exercise")
}

func preloadMealTemplate(query *gorm.DB) *gorm.DB {
	return query.
		Preload("Foods", func(db *gorm.DB) *gorm.DB {
			return db.Order("position ASC, id ASC")
		}).
		Preload("Foods.Food", func(db *gorm.DB) *gorm.DB {
			return db.Unscoped()
		})
}

func preloadWorkoutExercises(query *gorm.DB) *gorm.DB {
	return query.
		Preload("Exercises", func(db *gorm.DB) *gorm.DB {
			return db.Order("position ASC, id ASC")
		}).
		Preload("Exercises.Exercise")
}

func preloadMealFoods(query *gorm.DB) *gorm.DB {
	return query.
		Preload("Foods", func(db *gorm.DB) *gorm.DB {
			return db.Order("id ASC")
		}).
		Preload("Foods.Food", func(db *gorm.DB) *gorm.DB {
			return db.Unscoped()
		})
}

func (s *gormStore) ListWorkoutTemplates(ctx context.Context, authorID string) ([]librarySchema.WorkoutTemplate, error) {
	templates := make([]librarySchema.WorkoutTemplate, 0)
	err := preloadWorkoutTemplate(s.db.WithContext(ctx)).
		Where("author_id = ?", authorID).
		Order("id ASC").
		Find(&templates).Error
	return templates, err
}

func (s *gormStore) GetWorkoutTemplate(ctx context.Context, authorID string, id uint) (librarySchema.WorkoutTemplate, bool, error) {
	var template librarySchema.WorkoutTemplate
	err := preloadWorkoutTemplate(s.db.WithContext(ctx)).
		Where("id = ? AND author_id = ?", id, authorID).
		First(&template).Error
	if errors.Is(err, gorm.ErrRecordNotFound) {
		return librarySchema.WorkoutTemplate{}, false, nil
	}
	if err != nil {
		return librarySchema.WorkoutTemplate{}, false, err
	}
	return template, true, nil
}

func (s *gormStore) CountWorkoutTemplates(ctx context.Context, authorID string) (int, error) {
	var count int64
	err := s.db.WithContext(ctx).
		Model(&librarySchema.WorkoutTemplate{}).
		Where("author_id = ?", authorID).
		Count(&count).Error
	return int(count), err
}

func (s *gormStore) InsertWorkoutTemplate(ctx context.Context, template *librarySchema.WorkoutTemplate) error {
	return s.db.WithContext(ctx).Transaction(func(tx *gorm.DB) error {
		exercises := template.Exercises
		template.Exercises = nil
		if err := tx.Omit(clause.Associations).Create(template).Error; err != nil {
			return err
		}
		for i := range exercises {
			exercise := &exercises[i]
			exercise.Model = gorm.Model{}
			exercise.TemplateID = template.ID
			if err := tx.Omit(clause.Associations).Create(exercise).Error; err != nil {
				return err
			}
		}
		template.Exercises = exercises
		return preloadWorkoutTemplate(tx).First(template, template.ID).Error
	})
}

func (s *gormStore) UpdateWorkoutTemplate(ctx context.Context, template *librarySchema.WorkoutTemplate) error {
	return s.db.WithContext(ctx).Transaction(func(tx *gorm.DB) error {
		if err := tx.Model(&librarySchema.WorkoutTemplate{}).
			Where("id = ? AND author_id = ?", template.ID, template.AuthorID).
			Updates(map[string]interface{}{
				"name":        template.Name,
				"day_of_week": template.DayOfWeek,
			}).Error; err != nil {
			return err
		}
		if err := tx.Where("template_id = ?", template.ID).
			Delete(&librarySchema.WorkoutTemplateExercise{}).Error; err != nil {
			return err
		}
		exercises := template.Exercises
		for i := range exercises {
			exercise := &exercises[i]
			exercise.Model = gorm.Model{}
			exercise.TemplateID = template.ID
			if err := tx.Omit(clause.Associations).Create(exercise).Error; err != nil {
				return err
			}
		}
		template.Exercises = nil
		return preloadWorkoutTemplate(tx).First(template, template.ID).Error
	})
}

func (s *gormStore) DeleteWorkoutTemplate(ctx context.Context, authorID string, id uint) (librarySchema.WorkoutTemplate, bool, error) {
	template, found, err := s.GetWorkoutTemplate(ctx, authorID, id)
	if err != nil || !found {
		return librarySchema.WorkoutTemplate{}, found, err
	}
	err = s.db.WithContext(ctx).Transaction(func(tx *gorm.DB) error {
		if err := tx.Where("template_id = ?", template.ID).
			Delete(&librarySchema.WorkoutTemplateExercise{}).Error; err != nil {
			return err
		}
		return tx.Omit(clause.Associations).Delete(&template).Error
	})
	if err != nil {
		return librarySchema.WorkoutTemplate{}, false, err
	}
	return template, true, nil
}

func (s *gormStore) ListMealTemplates(ctx context.Context, authorID string) ([]librarySchema.MealTemplate, error) {
	templates := make([]librarySchema.MealTemplate, 0)
	err := preloadMealTemplate(s.db.WithContext(ctx)).
		Where("author_id = ?", authorID).
		Order("id ASC").
		Find(&templates).Error
	return templates, err
}

func (s *gormStore) GetMealTemplate(ctx context.Context, authorID string, id uint) (librarySchema.MealTemplate, bool, error) {
	var template librarySchema.MealTemplate
	err := preloadMealTemplate(s.db.WithContext(ctx)).
		Where("id = ? AND author_id = ?", id, authorID).
		First(&template).Error
	if errors.Is(err, gorm.ErrRecordNotFound) {
		return librarySchema.MealTemplate{}, false, nil
	}
	if err != nil {
		return librarySchema.MealTemplate{}, false, err
	}
	return template, true, nil
}

func (s *gormStore) CountMealTemplates(ctx context.Context, authorID string) (int, error) {
	var count int64
	err := s.db.WithContext(ctx).
		Model(&librarySchema.MealTemplate{}).
		Where("author_id = ?", authorID).
		Count(&count).Error
	return int(count), err
}

func (s *gormStore) InsertMealTemplate(ctx context.Context, template *librarySchema.MealTemplate) error {
	return s.db.WithContext(ctx).Transaction(func(tx *gorm.DB) error {
		foods := template.Foods
		template.Foods = nil
		if err := tx.Omit(clause.Associations).Create(template).Error; err != nil {
			return err
		}
		for i := range foods {
			food := &foods[i]
			food.Model = gorm.Model{}
			food.TemplateID = template.ID
			if err := tx.Omit(clause.Associations).Create(food).Error; err != nil {
				return err
			}
		}
		template.Foods = foods
		return preloadMealTemplate(tx).First(template, template.ID).Error
	})
}

func (s *gormStore) UpdateMealTemplate(ctx context.Context, template *librarySchema.MealTemplate) error {
	return s.db.WithContext(ctx).Transaction(func(tx *gorm.DB) error {
		if err := tx.Model(&librarySchema.MealTemplate{}).
			Where("id = ? AND author_id = ?", template.ID, template.AuthorID).
			Updates(map[string]interface{}{
				"name": template.Name,
				"hour": template.Hour,
			}).Error; err != nil {
			return err
		}
		if err := tx.Where("template_id = ?", template.ID).
			Delete(&librarySchema.MealTemplateFood{}).Error; err != nil {
			return err
		}
		foods := template.Foods
		for i := range foods {
			food := &foods[i]
			food.Model = gorm.Model{}
			food.TemplateID = template.ID
			if err := tx.Omit(clause.Associations).Create(food).Error; err != nil {
				return err
			}
		}
		template.Foods = nil
		return preloadMealTemplate(tx).First(template, template.ID).Error
	})
}

func (s *gormStore) DeleteMealTemplate(ctx context.Context, authorID string, id uint) (librarySchema.MealTemplate, bool, error) {
	template, found, err := s.GetMealTemplate(ctx, authorID, id)
	if err != nil || !found {
		return librarySchema.MealTemplate{}, found, err
	}
	err = s.db.WithContext(ctx).Transaction(func(tx *gorm.DB) error {
		if err := tx.Where("template_id = ?", template.ID).
			Delete(&librarySchema.MealTemplateFood{}).Error; err != nil {
			return err
		}
		return tx.Omit(clause.Associations).Delete(&template).Error
	})
	if err != nil {
		return librarySchema.MealTemplate{}, false, err
	}
	return template, true, nil
}

func (s *gormStore) ExercisesVisible(ctx context.Context, authorID string, ids []uint) (map[uint]bool, error) {
	visible := make(map[uint]bool, len(ids))
	if len(ids) == 0 {
		return visible, nil
	}
	var found []uint
	err := s.db.WithContext(ctx).
		Model(&workoutSchema.Exercise{}).
		Where("id IN ? AND (author_id IS NULL OR author_id = '' OR author_id = ?)", ids, authorID).
		Pluck("id", &found).Error
	if err != nil {
		return nil, err
	}
	for _, id := range found {
		visible[id] = true
	}
	return visible, nil
}

func (s *gormStore) FoodsVisible(ctx context.Context, authorID string, ids []uint) (map[uint]bool, error) {
	visible := make(map[uint]bool, len(ids))
	if len(ids) == 0 {
		return visible, nil
	}
	var found []uint
	err := s.db.WithContext(ctx).
		Model(&dietSchema.Food{}).
		Where("id IN ? AND (author_id IS NULL OR author_id = ?)", ids, authorID).
		Pluck("id", &found).Error
	if err != nil {
		return nil, err
	}
	for _, id := range found {
		visible[id] = true
	}
	return visible, nil
}

func (s *gormStore) WorkoutNameTaken(ctx context.Context, studentID, name string) (bool, error) {
	var count int64
	err := s.db.WithContext(ctx).
		Model(&workoutSchema.Workout{}).
		Where("student_id = ? AND name = ?", studentID, name).
		Count(&count).Error
	return count > 0, err
}

func (s *gormStore) WorkoutDayTaken(ctx context.Context, studentID string, day uint) (bool, error) {
	var count int64
	err := s.db.WithContext(ctx).
		Model(&workoutSchema.Workout{}).
		Where("student_id = ? AND day_of_week = ?", studentID, day).
		Count(&count).Error
	return count > 0, err
}

func (s *gormStore) InsertWorkout(ctx context.Context, work *workoutSchema.Workout) error {
	return s.db.WithContext(ctx).Transaction(func(tx *gorm.DB) error {
		exercises := work.Exercises
		work.Exercises = nil
		if err := tx.Omit(clause.Associations).Create(work).Error; err != nil {
			return err
		}
		for i := range exercises {
			exercise := &exercises[i]
			exercise.Model = gorm.Model{}
			exercise.WorkoutID = work.ID
			if err := tx.Omit(clause.Associations).Create(exercise).Error; err != nil {
				return err
			}
		}
		work.Exercises = exercises
		return preloadWorkoutExercises(tx).First(work, work.ID).Error
	})
}

func (s *gormStore) WorkoutForStudent(ctx context.Context, studentID string, workoutID uint) (workoutSchema.Workout, bool, error) {
	var work workoutSchema.Workout
	err := preloadWorkoutExercises(s.db.WithContext(ctx)).
		Where("id = ? AND student_id = ?", workoutID, studentID).
		First(&work).Error
	if errors.Is(err, gorm.ErrRecordNotFound) {
		return workoutSchema.Workout{}, false, nil
	}
	if err != nil {
		return workoutSchema.Workout{}, false, err
	}
	return work, true, nil
}

func (s *gormStore) MealNameTaken(ctx context.Context, studentID, name string) (bool, error) {
	var count int64
	err := s.db.WithContext(ctx).
		Model(&dietSchema.Meal{}).
		Where("student_id = ? AND name = ?", studentID, name).
		Count(&count).Error
	return count > 0, err
}

func (s *gormStore) InsertMeal(ctx context.Context, meal *dietSchema.Meal) error {
	return s.db.WithContext(ctx).Transaction(func(tx *gorm.DB) error {
		foods := meal.Foods
		meal.Foods = nil
		if err := tx.Omit(clause.Associations).Create(meal).Error; err != nil {
			return err
		}
		for i := range foods {
			food := &foods[i]
			food.Model = gorm.Model{}
			food.MealID = meal.ID
			if err := tx.Omit(clause.Associations).Create(food).Error; err != nil {
				return err
			}
		}
		meal.Foods = foods
		return preloadMealFoods(tx).First(meal, meal.ID).Error
	})
}
