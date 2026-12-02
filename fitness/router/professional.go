package router

import (
	"health/handler/health/professional"

	"github.com/gin-gonic/gin"
)

func initProfessionalRoutes(api *gin.Engine) {
	api.GET("professionals", professional.ListProfessionalsHandler)
}
