package student

import (
	"net/http"
	"strings"
	"time"

	"health/helper"
	"health/integration/users"
	"health/schemas/link"
	"health/service/links"

	"github.com/gin-gonic/gin"
)

const (
	directionSent     = "sent"
	directionReceived = "received"
)

// ListInvitesHandler lista convites: enviados (profissional) ou recebidos (aluno).
// @Summary Lista convites pendentes
// @Description Contas com papel de aluno e de profissional escolhem o lado com direction=sent|received; o padrão é recebido para aluno e enviado para profissional.
// @Tags Alunos
// @Produce json
// @Param direction query string false "sent ou received"
// @Success 200 {object} map[string]interface{}
// @Failure 400 {object} helper.ErrorResponse
// @Failure 401 {object} helper.ErrorResponse
// @Failure 403 {object} helper.ErrorResponse
// @Router /students/invites [get]
func ListInvitesHandler(ctx *gin.Context) {
	caller, exists := helper.GatewayCaller(ctx)
	if !exists {
		helper.SendErrorDefault(ctx, http.StatusUnauthorized, localizerOf(ctx))
		return
	}

	direction := strings.ToLower(strings.TrimSpace(ctx.Query("direction")))
	if direction != "" && direction != directionSent && direction != directionReceived {
		sendLocalizedError(ctx, http.StatusBadRequest, "invalidDirection")
		return
	}

	_ = links.ExpireDue(time.Now())

	switch direction {
	case directionReceived:
		listReceivedInvites(ctx, caller)
		return
	case directionSent:
		listSentInvites(ctx, caller)
		return
	}

	// A conta pode acumular os dois papéis: o aluno tem prioridade para não
	// esconder os convites recebidos. O cliente escolhe o lado com direction.
	if caller.IsStudent() {
		listReceivedInvites(ctx, caller)
		return
	}
	if caller.IsProfessional() {
		listSentInvites(ctx, caller)
		return
	}
	helper.SendErrorDefault(ctx, http.StatusForbidden, localizerOf(ctx))
}

func listSentInvites(ctx *gin.Context, caller helper.Caller) {
	if !caller.IsProfessional() {
		helper.SendErrorDefault(ctx, http.StatusForbidden, localizerOf(ctx))
		return
	}

	pending, err := links.PendingForProfessional(caller.ID)
	if err != nil {
		helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizerOf(ctx))
		return
	}

	cards := make([]InviteCard, 0, len(pending))
	for _, relation := range pending {
		cards = append(cards, ConvertLinkToInviteCard(relation))
	}

	helper.SendSuccess(ctx, cards)
}

func listReceivedInvites(ctx *gin.Context, caller helper.Caller) {
	if !caller.IsStudent() {
		helper.SendErrorDefault(ctx, http.StatusForbidden, localizerOf(ctx))
		return
	}

	profile, denied := callerProfile(caller)
	if denied != nil {
		helper.SendErrorDefault(ctx, *denied, localizerOf(ctx))
		return
	}

	pending, err := links.PendingByEmail(normalizeEmail(profile.Email))
	if err != nil {
		helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizerOf(ctx))
		return
	}

	professionals := map[string]users.Profile{}
	if users.Enabled() && len(pending) > 0 {
		ids := make([]string, 0, len(pending))
		for _, relation := range pending {
			ids = append(ids, relation.ProfessionalID)
		}
		if fetched, fetchErr := users.List(ids); fetchErr == nil {
			professionals = fetched
		}
	}

	cards := make([]IncomingInviteCard, 0, len(pending))
	for _, relation := range pending {
		cards = append(cards, ConvertLinkToIncomingInvite(relation, professionals[relation.ProfessionalID]))
	}

	helper.SendSuccess(ctx, cards)
}

// ResendInviteHandler reenvia um convite pendente ou expirado.
// Reenviar não cria novo convite nem vínculo ativo, então não passa pelo gate
// de limite de alunos (PENDING não conta como aluno ativo).
// @Summary Reenvia um convite
// @Tags Alunos
// @Produce json
// @Param id path int true "ID do convite"
// @Success 200 {object} InviteCard
// @Failure 400 {object} helper.ErrorResponse
// @Failure 401 {object} helper.ErrorResponse
// @Failure 404 {object} helper.ErrorResponse
// @Router /students/invites/{id}/resend [post]
func ResendInviteHandler(ctx *gin.Context) {
	caller, exists := helper.GatewayCaller(ctx)
	if !exists {
		helper.SendErrorDefault(ctx, http.StatusUnauthorized, localizerOf(ctx))
		return
	}

	id := parseUintParam(ctx.Param("id"))
	if id == 0 {
		sendLocalizedError(ctx, http.StatusBadRequest, "invalidId")
		return
	}

	relation, found := ownedLink(id, caller)
	if !found || relation.ProfessionalID != caller.ID {
		helper.SendErrorDefault(ctx, http.StatusNotFound, localizerOf(ctx))
		return
	}
	if relation.Status != link.StatusPending && relation.Status != link.StatusExpired {
		sendLocalizedError(ctx, http.StatusBadRequest, "invalidInvite")
		return
	}

	token, err := newToken()
	if err != nil {
		helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizerOf(ctx))
		return
	}

	now := time.Now()
	relation.Token = token
	relation.Status = link.StatusPending
	relation.ExpiresAt = now.Add(inviteTTL())

	if err := db.Model(&link.StudentProfessional{}).
		Where("id = ?", relation.ID).
		Updates(map[string]interface{}{
			"token":      relation.Token,
			"status":     relation.Status,
			"expires_at": relation.ExpiresAt,
		}).Error; err != nil {
		helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizerOf(ctx))
		return
	}

	sendInviteEmail(relation, professionalName(caller))

	helper.SendSuccess(ctx, ConvertLinkToInviteCard(relation))
}

// RevokeInviteHandler revoga um convite pendente.
// @Summary Revoga um convite
// @Tags Alunos
// @Produce json
// @Param id path int true "ID do convite"
// @Success 200 {object} InviteCard
// @Failure 401 {object} helper.ErrorResponse
// @Failure 404 {object} helper.ErrorResponse
// @Router /students/invites/{id} [delete]
func RevokeInviteHandler(ctx *gin.Context) {
	caller, exists := helper.GatewayCaller(ctx)
	if !exists {
		helper.SendErrorDefault(ctx, http.StatusUnauthorized, localizerOf(ctx))
		return
	}

	id := parseUintParam(ctx.Param("id"))
	if id == 0 {
		sendLocalizedError(ctx, http.StatusBadRequest, "invalidId")
		return
	}

	relation, found := ownedLink(id, caller)
	if !found || relation.ProfessionalID != caller.ID || relation.Status != link.StatusPending {
		helper.SendErrorDefault(ctx, http.StatusNotFound, localizerOf(ctx))
		return
	}

	if err := db.Model(&link.StudentProfessional{}).
		Where("id = ? AND status = ?", relation.ID, link.StatusPending).
		Update("status", link.StatusRevoked).Error; err != nil {
		helper.SendErrorDefault(ctx, http.StatusInternalServerError, localizerOf(ctx))
		return
	}
	relation.Status = link.StatusRevoked

	helper.SendSuccess(ctx, ConvertLinkToInviteCard(relation))
}
