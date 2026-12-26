package router

import (
	"health/handler/health/library"

	"github.com/gin-gonic/gin"
)

func initLibraryRoutes(api *gin.Engine) {
	library.InitHandler()

	api.GET("library/workouts", library.ListWorkoutTemplatesHandler)
	api.POST("library/workouts", library.CreateWorkoutTemplateHandler)
	api.POST("library/workouts/from-workout", library.SaveWorkoutTemplateFromWorkoutHandler)
	api.GET("library/workouts/:id", library.GetWorkoutTemplateHandler)
	api.PUT("library/workouts/:id", library.UpdateWorkoutTemplateHandler)
	api.DELETE("library/workouts/:id", library.DeleteWorkoutTemplateHandler)
	api.POST("library/workouts/:id/apply", library.ApplyWorkoutTemplateHandler)

	api.GET("library/meals", library.ListMealTemplatesHandler)
	api.POST("library/meals", library.CreateMealTemplateHandler)
	api.GET("library/meals/:id", library.GetMealTemplateHandler)
	api.PUT("library/meals/:id", library.UpdateMealTemplateHandler)
	api.DELETE("library/meals/:id", library.DeleteMealTemplateHandler)
	api.POST("library/meals/:id/apply", library.ApplyMealTemplateHandler)
}
