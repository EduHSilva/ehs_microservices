package professional

import (
	"encoding/json"
	"errors"
	"net/http"
	"net/http/httptest"
	"testing"

	"health/helper"
	"health/integration/users"

	"github.com/gin-gonic/gin"
	"github.com/nicksnyder/go-i18n/v2/i18n"
	"golang.org/x/text/language"
)

func testLocalizer() *i18n.Localizer {
	bundle := i18n.NewBundle(language.English)
	bundle.AddMessages(language.English,
		&i18n.Message{ID: "unauthorized", Other: "unauthorized"},
		&i18n.Message{ID: "unavailable", Other: "unavailable"},
		&i18n.Message{ID: "notFound", Other: "not found"},
		&i18n.Message{ID: "forbidden", Other: "forbidden"},
	)
	return i18n.NewLocalizer(bundle, "en")
}

func stubUsers(t *testing.T, enabled bool, list func(string) ([]users.Profile, error)) {
	t.Helper()
	originalEnabled := usersEnabled
	originalList := listUsersByRole
	usersEnabled = func() bool { return enabled }
	listUsersByRole = list
	t.Cleanup(func() {
		usersEnabled = originalEnabled
		listUsersByRole = originalList
	})
}

func callList(t *testing.T, authenticated bool) *httptest.ResponseRecorder {
	t.Helper()
	gin.SetMode(gin.TestMode)
	engine := gin.New()
	engine.Use(func(ctx *gin.Context) {
		ctx.Set("i18n", testLocalizer())
		ctx.Next()
	})
	engine.GET("/professionals", ListProfessionalsHandler)

	request := httptest.NewRequest(http.MethodGet, "/professionals", nil)
	if authenticated {
		request.Header.Set(helper.UserIDHeader, "student-1")
		request.Header.Set(helper.UserRolesHeader, helper.RoleStudent)
	}
	recorder := httptest.NewRecorder()
	engine.ServeHTTP(recorder, request)
	return recorder
}

func decodeCards(t *testing.T, recorder *httptest.ResponseRecorder) []ProfessionalCard {
	t.Helper()
	var envelope struct {
		Message string             `json:"message"`
		Data    []ProfessionalCard `json:"data"`
	}
	if err := json.Unmarshal(recorder.Body.Bytes(), &envelope); err != nil {
		t.Fatalf("decode body %s: %v", recorder.Body.String(), err)
	}
	return envelope.Data
}

func TestListProfessionalsRequiresGatewayCaller(t *testing.T) {
	stubUsers(t, true, func(string) ([]users.Profile, error) {
		t.Fatal("não deve consultar usuários sem autenticação")
		return nil, nil
	})

	recorder := callList(t, false)
	if recorder.Code != http.StatusUnauthorized {
		t.Fatalf("esperava 401, veio %d: %s", recorder.Code, recorder.Body.String())
	}
}

func TestListProfessionalsDisabledUsersReturnsEmpty(t *testing.T) {
	stubUsers(t, false, func(string) ([]users.Profile, error) {
		t.Fatal("não deve consultar usuários quando integração está desabilitada")
		return nil, nil
	})

	recorder := callList(t, true)
	if recorder.Code != http.StatusOK {
		t.Fatalf("esperava 200, veio %d: %s", recorder.Code, recorder.Body.String())
	}
	cards := decodeCards(t, recorder)
	if cards == nil || len(cards) != 0 {
		t.Fatalf("esperava lista vazia ([]), veio %#v", cards)
	}
}

func TestListProfessionalsDeduplicatesRolesFiltersAndSorts(t *testing.T) {
	stubUsers(t, true, func(role string) ([]users.Profile, error) {
		switch role {
		case helper.RolePersonal:
			return []users.Profile{
				{ID: "both", Username: "Zeca", Status: "OK"},
				{ID: "personal", Username: "ana", Status: "OK"},
				{ID: "inactive", Username: "Bloqueado", Status: "BLOCKED"},
				{ID: "  ", Username: "Sem ID", Status: "OK"},
				{ID: "pending", Username: "Pendente", Status: "WAITING_CONFIRMATION"},
			}, nil
		case helper.RoleNutritionist:
			return []users.Profile{
				{ID: "both", Username: "Zeca", Status: "OK"},
				{ID: "nutrition", Username: "Bia", Status: "OK"},
			}, nil
		default:
			t.Fatalf("role inesperada: %s", role)
			return nil, nil
		}
	})

	recorder := callList(t, true)
	if recorder.Code != http.StatusOK {
		t.Fatalf("esperava 200, veio %d: %s", recorder.Code, recorder.Body.String())
	}
	cards := decodeCards(t, recorder)
	if len(cards) != 3 {
		t.Fatalf("esperava 3 profissionais após filtro/dedupe, veio %+v", cards)
	}

	wantOrder := []string{"ana", "Bia", "Zeca"}
	for i, expected := range wantOrder {
		if cards[i].Name != expected {
			t.Fatalf("ordem inesperada em %d: %+v", i, cards)
		}
	}

	byID := map[string]ProfessionalCard{}
	for _, card := range cards {
		byID[card.ID] = card
	}
	if domains := byID["both"].Domains; len(domains) != 2 || domains[0] != domainPersonal || domains[1] != domainNutritionist {
		t.Fatalf("quem tem as duas roles deve ter os dois domínios: %+v", byID["both"])
	}
	if domains := byID["personal"].Domains; len(domains) != 1 || domains[0] != domainPersonal {
		t.Fatalf("domínio inesperado para personal: %+v", byID["personal"])
	}
	if domains := byID["nutrition"].Domains; len(domains) != 1 || domains[0] != domainNutritionist {
		t.Fatalf("domínio inesperado para nutricionista: %+v", byID["nutrition"])
	}
	if _, exists := byID["inactive"]; exists {
		t.Fatal("usuário inativo não pode aparecer no diretório")
	}
	if _, exists := byID["pending"]; exists {
		t.Fatal("usuário sem status OK não pode aparecer no diretório")
	}
}

func TestListProfessionalsReturns503WhenUsersFail(t *testing.T) {
	stubUsers(t, true, func(role string) ([]users.Profile, error) {
		if role == helper.RoleNutritionist {
			return nil, errors.New("users down")
		}
		return []users.Profile{{ID: "p1", Username: "Ana", Status: "OK"}}, nil
	})

	recorder := callList(t, true)
	if recorder.Code != http.StatusServiceUnavailable {
		t.Fatalf("esperava 503, veio %d: %s", recorder.Code, recorder.Body.String())
	}
}
