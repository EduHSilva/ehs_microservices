package strava

import (
	"context"
	"encoding/json"

	"health/config"
	stravaservice "health/service/strava"

	"github.com/gin-gonic/gin"
	"github.com/nicksnyder/go-i18n/v2/i18n"
	"golang.org/x/text/language"
)

// Integration is the Strava service contract used by the handlers.
type Integration interface {
	Status(ctx context.Context, userID string) (stravaservice.Status, error)
	Connect(ctx context.Context, userID string) (stravaservice.ConnectResult, error)
	Callback(ctx context.Context, input stravaservice.CallbackInput) error
	Sync(ctx context.Context, userID string) (stravaservice.SyncResult, error)
	Disconnect(ctx context.Context, userID string) error
	ReturnURL(status string) string
}

var (
	logger *config.Logger
	svc    Integration
)

func InitHandler() {
	logger = config.GetLogger("handler strava")
	svc = stravaservice.NewService(
		stravaservice.NewStore(config.GetDB()),
		stravaservice.ConfigFromEnv(),
		nil,
	)
}

func SetService(service Integration) {
	svc = service
}

func localizerOf(ctx *gin.Context) *i18n.Localizer {
	getI18n, _ := ctx.Get("i18n")
	value, ok := getI18n.(*i18n.Localizer)
	if ok && value != nil {
		return value
	}
	bundle := config.GetBundler()
	if bundle == nil {
		bundle = i18n.NewBundle(language.English)
		bundle.RegisterUnmarshalFunc("json", json.Unmarshal)
		_, _ = bundle.LoadMessageFileFS(config.Files, "i18n/pt.json")
	}
	return i18n.NewLocalizer(bundle, "pt")
}
