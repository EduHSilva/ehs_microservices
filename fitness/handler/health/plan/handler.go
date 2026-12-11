package plan

import (
	"errors"
	"strconv"
	"strings"
	"time"

	"health/config"
	"health/helper"
	planSchema "health/schemas/plan"
	workoutSchema "health/schemas/workout"

	"github.com/gin-gonic/gin"
	"github.com/nicksnyder/go-i18n/v2/i18n"
	"gorm.io/gorm"
)

var (
	logger *config.Logger
	db     *gorm.DB
)

func InitHandler() {
	logger = config.GetLogger("handler plan")
	db = config.GetDB()
}

// errWorkoutNotOwned hides workouts of other students from the plan payload.
var errWorkoutNotOwned = errors.New("workout_ids inválido: o treino não pertence a este aluno")

func localizerOf(ctx *gin.Context) *i18n.Localizer {
	getI18n, _ := ctx.Get("i18n")
	return getI18n.(*i18n.Localizer)
}

func sendLocalizedError(ctx *gin.Context, status int, messageID string) {
	message := localizerOf(ctx).MustLocalize(&i18n.LocalizeConfig{MessageID: messageID})
	helper.SendError(ctx, status, message)
}

func parseUintParam(value string) uint {
	parsed, err := strconv.ParseUint(strings.TrimSpace(value), 10, 64)
	if err != nil {
		return 0
	}
	return uint(parsed)
}

// preloadPlan loads the sequential phases and the workouts linked to each one.
func preloadPlan(tx *gorm.DB) *gorm.DB {
	return tx.
		Preload("Phases", func(query *gorm.DB) *gorm.DB {
			return query.Order("position ASC, id ASC")
		}).
		Preload("Phases.Workouts", func(query *gorm.DB) *gorm.DB {
			return query.Order("id ASC")
		})
}

func loadPlan(studentID string, id uint) (planSchema.TrainingPlan, error) {
	item := planSchema.TrainingPlan{}
	err := preloadPlan(db.Where("id = ? AND student_id = ?", id, studentID)).First(&item).Error
	return item, err
}

func planNameTaken(studentID, name string, ignoreID uint) (bool, error) {
	query := db.Model(&planSchema.TrainingPlan{}).
		Where("student_id = ? AND lower(name) = lower(?)", studentID, strings.TrimSpace(name))
	if ignoreID > 0 {
		query = query.Where("id <> ?", ignoreID)
	}
	var count int64
	if err := query.Count(&count).Error; err != nil {
		return false, err
	}
	return count > 0, nil
}

// buildPhases converts the validated request into sequential phases. The
// client never sends the position: it follows the order of the payload.
func buildPhases(request planSchema.SavePlanRequest) []planSchema.TrainingPlanPhase {
	phases := make([]planSchema.TrainingPlanPhase, 0, len(request.Phases))
	for i, item := range request.Phases {
		phaseType, _ := item.PhaseType()
		phase := planSchema.TrainingPlanPhase{
			Type:                  phaseType,
			Position:              i + 1,
			DurationWeeks:         item.DurationWeeks,
			LoadAdjustmentPercent: item.LoadAdjustmentPercent,
			Notes:                 strings.TrimSpace(item.Notes),
		}
		for _, workoutID := range item.WorkoutIDs {
			phase.Workouts = append(phase.Workouts, planSchema.TrainingPlanPhaseWorkout{WorkoutID: workoutID})
		}
		phases = append(phases, phase)
	}
	return phases
}

func collectWorkoutIDs(request planSchema.SavePlanRequest) []uint {
	seen := map[uint]bool{}
	ids := make([]uint, 0)
	for _, phase := range request.Phases {
		for _, workoutID := range phase.WorkoutIDs {
			if seen[workoutID] {
				continue
			}
			seen[workoutID] = true
			ids = append(ids, workoutID)
		}
	}
	return ids
}

// ownedWorkoutMap validates that every linked workout belongs to the student
// and returns them indexed by id for the response.
func ownedWorkoutMap(studentID string, ids []uint) (map[uint]workoutSchema.Workout, error) {
	index := make(map[uint]workoutSchema.Workout, len(ids))
	if len(ids) == 0 {
		return index, nil
	}

	items := make([]workoutSchema.Workout, 0, len(ids))
	if err := db.Where("student_id = ? AND id IN ?", studentID, ids).Find(&items).Error; err != nil {
		return nil, err
	}
	for _, item := range items {
		index[item.ID] = item
	}
	if len(index) != len(ids) {
		return nil, errWorkoutNotOwned
	}
	return index, nil
}

func workoutMapForPlans(plans []planSchema.TrainingPlan) (map[uint]workoutSchema.Workout, error) {
	seen := map[uint]bool{}
	ids := make([]uint, 0)
	for _, item := range plans {
		for _, phase := range item.Phases {
			for _, link := range phase.Workouts {
				if seen[link.WorkoutID] {
					continue
				}
				seen[link.WorkoutID] = true
				ids = append(ids, link.WorkoutID)
			}
		}
	}
	if len(ids) == 0 {
		return map[uint]workoutSchema.Workout{}, nil
	}

	items := make([]workoutSchema.Workout, 0, len(ids))
	if err := db.Where("id IN ?", ids).Find(&items).Error; err != nil {
		return nil, err
	}
	index := make(map[uint]workoutSchema.Workout, len(items))
	for _, item := range items {
		index[item.ID] = item
	}
	return index, nil
}

func nowUTC() time.Time {
	return time.Now().UTC()
}
