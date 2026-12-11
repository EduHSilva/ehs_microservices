package router

import (
	"health/handler/health/workout"

	"github.com/gin-gonic/gin"
)

func initWorkoutRoutes(api *gin.Engine) {
	workout.InitHandler()

	api.GET("workouts", workout.GetWorkoutsHandler)
	api.GET("workout", workout.GetWorkoutHandler)
	api.POST("workout", workout.CreateWorkoutHandler)
	api.DELETE("workout", workout.DeleteWorkoutHandler)
	api.PUT("workout", workout.UpdateWorkoutHandler)
	api.PUT("workout/load", workout.UpdateWorkoutLoadHandler)
	api.PUT("workout/log", workout.UpsertWorkoutLogHandler)
	api.GET("workout/log", workout.GetWorkoutLogHandler)
	api.GET("workout/logs", workout.GetWorkoutLogsHandler)
	api.POST("workout/log/load", workout.CreateLoadChangeHandler)
	api.GET("workout/log/loads", workout.GetLoadChangesHandler)
	api.GET("workouts/week", workout.GetWorkoutWeekHandler)
	api.PUT("workouts/week", workout.UpdateWorkoutWeekHandler)
	api.GET("workout/exercises", workout.GetExercisesHandler)
	api.POST("workout/exercises", workout.CreateExerciseHandler)
	api.PUT("workout/exercises", workout.UpdateExerciseHandler)
}
