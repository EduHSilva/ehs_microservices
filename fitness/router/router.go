package router

import (
	"health/config"
	"health/docs"
	"net/http"
	"os"
	"strings"

	"github.com/gin-contrib/cors"
	"github.com/gin-gonic/gin"
	sentrygin "github.com/getsentry/sentry-go/gin"
	"github.com/nicksnyder/go-i18n/v2/i18n"
	swaggerFiles "github.com/swaggo/files"
	ginSwagger "github.com/swaggo/gin-swagger"
)

func Init() {
	applySwaggerBuildInfo()

	router := gin.Default()
	router.Use(sentrygin.New(sentrygin.Options{Repanic: true}))

	router.Use(cors.New(cors.Config{
		AllowOrigins: []string{"*"},
		AllowMethods: []string{"GET", "POST", "PUT", "PATCH", "DELETE"},
		AllowHeaders: []string{"Content-Type", "Authorization", "Accept-Language"},
	}))
	router.Use(localization)

	initRoutes(router)

	port := os.Getenv("PORT")
	if port == "" {
		port = os.Getenv("SERVICE_PORT")
	}
	if port == "" {
		port = "8080"
	}

	err := router.Run(":" + port)
	if err != nil {
		return

	}
}

func applySwaggerBuildInfo() {
	version := strings.TrimSpace(os.Getenv("APP_VERSION"))
	commit := strings.TrimSpace(os.Getenv("GIT_COMMIT"))
	if version != "" {
		docs.SwaggerInfo.Version = version
	}
	if version == "" && commit == "" {
		return
	}
	if version == "" {
		version = "dev"
	}
	if len(commit) > 12 {
		commit = commit[:12]
	}
	if commit == "" {
		commit = "unknown"
	}
	docs.SwaggerInfo.Description = strings.TrimSpace(docs.SwaggerInfo.Description) +
		"\n\nBuild: versão " + version + " · commit " + commit
}

func envOrDefault(name, fallback string) string {
	if value := strings.TrimSpace(os.Getenv(name)); value != "" {
		return value
	}
	return fallback
}

func localization(ctx *gin.Context) {
	locale := ctx.GetHeader("Accept-Language")
	if locale == "" {
		locale = "en"
	}

	ctx.Set("i18n", i18n.NewLocalizer(config.GetBundler(), locale))
	ctx.Set("locale", locale)
	ctx.Next()
}

func initRoutes(router *gin.Engine) {
	router.GET("/actuator/health", func(c *gin.Context) {
		c.JSON(http.StatusOK, gin.H{"status": "UP"})
	})

	router.GET("/actuator/info", func(c *gin.Context) {
		c.JSON(http.StatusOK, gin.H{
			"app": gin.H{
				"name":    "fitness",
				"version": envOrDefault("APP_VERSION", "dev"),
				"commit":  envOrDefault("GIT_COMMIT", "unknown"),
			},
		})
	})

	initWorkoutRoutes(router)
	initDietRoutes(router)
	initConfigRoutes(router)
	initPlanRoutes(router)
	initStudentRoutes(router)
	initProfessionalRoutes(router)
	initStravaRoutes(router)
	initLibraryRoutes(router)

	router.GET("/swagger/*any", ginSwagger.WrapHandler(swaggerFiles.Handler))
}
