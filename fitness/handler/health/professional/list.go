package professional

import (
	"net/http"
	"sort"
	"strings"

	"health/helper"
	"health/integration/users"

	"github.com/gin-gonic/gin"
	"github.com/nicksnyder/go-i18n/v2/i18n"
)

const (
	domainPersonal     = "PERSONAL"
	domainNutritionist = "NUTRITIONIST"
)

// Pontos de injeção para testes do handler.
var (
	usersEnabled    = users.Enabled
	listUsersByRole = users.ListByRole
)

// ProfessionalCard is the public directory entry shown to students.
// Contact details beyond the display name stay out of this response.
type ProfessionalCard struct {
	ID      string   `json:"id"`
	Name    string   `json:"name"`
	Domains []string `json:"domains"`
}

// ListProfessionalsHandler lista personal trainers e nutricionistas ativos.
// @Summary Lista profissionais
// @Description Diretório público (autenticado) de personal trainers e nutricionistas ativos.
// @Tags Profissionais
// @Produce json
// @Success 200 {array} ProfessionalCard
// @Failure 401 {object} helper.ErrorResponse
// @Failure 503 {object} helper.ErrorResponse
// @Router /professionals [get]
func ListProfessionalsHandler(ctx *gin.Context) {
	getI18n, _ := ctx.Get("i18n")
	localizer := getI18n.(*i18n.Localizer)

	if _, exists := helper.GatewayCaller(ctx); !exists {
		helper.SendErrorDefault(ctx, http.StatusUnauthorized, localizer)
		return
	}

	if !usersEnabled() {
		helper.SendSuccess(ctx, []ProfessionalCard{})
		return
	}

	cards := make(map[string]*ProfessionalCard)
	collect := func(role, domain string) error {
		profiles, err := listUsersByRole(role)
		if err != nil {
			return err
		}
		for _, profile := range profiles {
			if !profile.Active() || strings.TrimSpace(profile.ID) == "" {
				continue
			}
			card := cards[profile.ID]
			if card == nil {
				card = &ProfessionalCard{ID: profile.ID, Name: profile.Username}
				cards[profile.ID] = card
			}
			if !containsDomain(card.Domains, domain) {
				card.Domains = append(card.Domains, domain)
			}
		}
		return nil
	}

	if err := collect(helper.RolePersonal, domainPersonal); err != nil {
		helper.SendErrorDefault(ctx, http.StatusServiceUnavailable, localizer)
		return
	}
	if err := collect(helper.RoleNutritionist, domainNutritionist); err != nil {
		helper.SendErrorDefault(ctx, http.StatusServiceUnavailable, localizer)
		return
	}

	list := make([]ProfessionalCard, 0, len(cards))
	for _, card := range cards {
		list = append(list, *card)
	}
	sort.Slice(list, func(i, j int) bool {
		return strings.ToLower(list[i].Name) < strings.ToLower(list[j].Name)
	})

	helper.SendSuccess(ctx, list)
}

func containsDomain(domains []string, domain string) bool {
	for _, current := range domains {
		if current == domain {
			return true
		}
	}
	return false
}
