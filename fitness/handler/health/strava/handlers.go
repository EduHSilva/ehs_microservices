package strava

import (
	"errors"
	"net/http"

	"health/helper"
	stravaservice "health/service/strava"

	"github.com/gin-gonic/gin"
)

// StatusHandler devolve o estado da conexão Strava do próprio usuário.
// @Summary Status da integração Strava
// @Tags Strava
// @Produce json
// @Success 200 {object} map[string]interface{}
// @Failure 401 {object} helper.ErrorResponse
// @Failure 500 {object} helper.ErrorResponse
// @Router /strava/status [get]
func StatusHandler(ctx *gin.Context) {
	userID, ok := helper.GatewayUserID(ctx)
	if !ok {
		helper.SendErrorDefault(ctx, http.StatusUnauthorized, localizerOf(ctx))
		return
	}

	status, err := svc.Status(ctx.Request.Context(), userID)
	if err != nil {
		if logger != nil {
			logger.ErrF("strava status failed: %v", err)
		}
		helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizerOf(ctx))
		return
	}
	helper.SendSuccess(ctx, convertStatus(status))
}

// ConnectHandler inicia o fluxo OAuth do Strava e devolve a URL de autorização.
// @Summary Inicia a conexão com o Strava
// @Tags Strava
// @Produce json
// @Success 200 {object} map[string]interface{}
// @Failure 401 {object} helper.ErrorResponse
// @Failure 503 {object} helper.ErrorResponse
// @Router /strava/connect [post]
func ConnectHandler(ctx *gin.Context) {
	userID, ok := helper.GatewayUserID(ctx)
	if !ok {
		helper.SendErrorDefault(ctx, http.StatusUnauthorized, localizerOf(ctx))
		return
	}

	result, err := svc.Connect(ctx.Request.Context(), userID)
	if err != nil {
		if errors.Is(err, stravaservice.ErrNotConfigured) {
			helper.SendError(ctx, http.StatusServiceUnavailable, "Integração com Strava não configurada")
			return
		}
		if logger != nil {
			logger.ErrF("strava connect failed: %v", err)
		}
		helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizerOf(ctx))
		return
	}
	helper.SendSuccess(ctx, convertConnect(result))
}

// CallbackHandler recebe o redirecionamento público do Strava, valida o state
// de uso único, troca o code por tokens e redireciona o navegador ao frontend.
// @Summary Callback OAuth do Strava
// @Tags Strava
// @Param code query string false "Código de autorização"
// @Param state query string false "State de uso único"
// @Param scope query string false "Escopos concedidos"
// @Param error query string false "Erro de autorização"
// @Success 302
// @Router /strava/callback [get]
func CallbackHandler(ctx *gin.Context) {
	err := svc.Callback(ctx.Request.Context(), stravaservice.CallbackInput{
		Code:  ctx.Query("code"),
		State: ctx.Query("state"),
		Scope: ctx.Query("scope"),
		Error: ctx.Query("error"),
	})
	if err != nil {
		if logger != nil {
			logger.WarnF("strava callback failed: %v", err)
		}
		ctx.Redirect(http.StatusFound, svc.ReturnURL("error"))
		return
	}
	ctx.Redirect(http.StatusFound, svc.ReturnURL("connected"))
}

// SyncHandler importa manualmente as atividades de cardio recentes do Strava.
// @Summary Sincroniza atividades do Strava
// @Tags Strava
// @Produce json
// @Success 200 {object} map[string]interface{}
// @Failure 401 {object} helper.ErrorResponse
// @Failure 409 {object} helper.ErrorResponse
// @Failure 429 {object} helper.ErrorResponse
// @Failure 503 {object} helper.ErrorResponse
// @Router /strava/sync [post]
func SyncHandler(ctx *gin.Context) {
	userID, ok := helper.GatewayUserID(ctx)
	if !ok {
		helper.SendErrorDefault(ctx, http.StatusUnauthorized, localizerOf(ctx))
		return
	}

	result, err := svc.Sync(ctx.Request.Context(), userID)
	if err != nil {
		if logger != nil && err != stravaservice.ErrNotConnected {
			logger.WarnF("strava sync failed: %v", err)
		}
		writeSyncError(ctx, err)
		return
	}
	helper.SendSuccess(ctx, convertSync(result))
}

// DisconnectHandler remove a conexão Strava, as atividades importadas e zera o
// cardio Strava dos históricos (o cardio manual é preservado).
// @Summary Desconecta a conta do Strava
// @Tags Strava
// @Produce json
// @Success 200 {object} map[string]interface{}
// @Failure 401 {object} helper.ErrorResponse
// @Failure 500 {object} helper.ErrorResponse
// @Router /strava/disconnect [delete]
func DisconnectHandler(ctx *gin.Context) {
	userID, ok := helper.GatewayUserID(ctx)
	if !ok {
		helper.SendErrorDefault(ctx, http.StatusUnauthorized, localizerOf(ctx))
		return
	}

	if err := svc.Disconnect(ctx.Request.Context(), userID); err != nil {
		if logger != nil {
			logger.ErrF("strava disconnect failed: %v", err)
		}
		helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizerOf(ctx))
		return
	}
	helper.SendSuccess(ctx, map[string]bool{"disconnected": true})
}

func writeSyncError(ctx *gin.Context, err error) {
	switch {
	case errors.Is(err, stravaservice.ErrNotConfigured):
		helper.SendError(ctx, http.StatusServiceUnavailable, "Integração com Strava não configurada")
	case errors.Is(err, stravaservice.ErrNotConnected):
		helper.SendError(ctx, http.StatusConflict, "Conecte sua conta do Strava para sincronizar")
	case errors.Is(err, stravaservice.ErrReconnectRequired):
		helper.SendError(ctx, http.StatusConflict, "Reconecte sua conta do Strava")
	case errors.Is(err, stravaservice.ErrRateLimited):
		helper.SendError(ctx, http.StatusTooManyRequests, "Limite de requisições do Strava atingido; tente novamente em instantes")
	case errors.Is(err, stravaservice.ErrUpstream):
		helper.SendError(ctx, http.StatusServiceUnavailable, "Strava indisponível no momento")
	default:
		helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizerOf(ctx))
	}
}
