package router

import (
	"health/handler/health/plan"

	"github.com/gin-gonic/gin"
)

func initPlanRoutes(api *gin.Engine) {
	plan.InitHandler()

	api.GET("plans", plan.GetPlansHandler)
	api.POST("plans", plan.CreatePlanHandler)
	api.GET("plans/:id", plan.GetPlanHandler)
	api.PUT("plans/:id", plan.UpdatePlanHandler)
	api.DELETE("plans/:id", plan.DeletePlanHandler)
	api.POST("plans/:id/activate", plan.ActivatePlanHandler)
}
