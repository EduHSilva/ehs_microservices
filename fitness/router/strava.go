package router

import (
	stravahandler "health/handler/health/strava"

	"github.com/gin-gonic/gin"
)

func initStravaRoutes(api *gin.Engine) {
	stravahandler.InitHandler()

	api.GET("/strava/status", stravahandler.StatusHandler)
	api.POST("/strava/connect", stravahandler.ConnectHandler)
	api.GET("/strava/callback", stravahandler.CallbackHandler)
	api.POST("/strava/sync", stravahandler.SyncHandler)
	api.DELETE("/strava/disconnect", stravahandler.DisconnectHandler)
}
