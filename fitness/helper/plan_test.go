package helper

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"testing"

	"github.com/gin-gonic/gin"
)

func TestSendPlanLimitExceededBody(t *testing.T) {
	gin.SetMode(gin.TestMode)
	engine := gin.New()
	engine.GET("/limit", func(ctx *gin.Context) {
		SendPlanLimitExceeded(ctx, PlanFeatureActiveStudents, 10, 10, "Limite atingido")
	})

	recorder := httptest.NewRecorder()
	engine.ServeHTTP(recorder, httptest.NewRequest(http.MethodGet, "/limit", nil))

	if recorder.Code != http.StatusPaymentRequired {
		t.Fatalf("expected 402, got %d: %s", recorder.Code, recorder.Body.String())
	}
	if contentType := recorder.Header().Get("Content-Type"); contentType != "application/json; charset=utf-8" {
		t.Fatalf("unexpected content type: %q", contentType)
	}
	expected := `{"code":"PLAN_LIMIT_EXCEEDED","feature":"activeStudents","limit":10,"current":10,"message":"Limite atingido"}`
	if recorder.Body.String() != expected {
		t.Fatalf("unexpected 402 body:\nwant: %s\ngot:  %s", expected, recorder.Body.String())
	}

	var decoded map[string]any
	if err := json.Unmarshal(recorder.Body.Bytes(), &decoded); err != nil {
		t.Fatalf("decode 402 body: %v", err)
	}
	if len(decoded) != 5 {
		t.Fatalf("402 body must contain exactly 5 fields, got %v", decoded)
	}
	if decoded["feature"] != PlanFeatureActiveStudents || decoded["limit"].(float64) != 10 || decoded["current"].(float64) != 10 {
		t.Fatalf("unexpected 402 fields: %v", decoded)
	}
}

func TestCallerIsAdmin(t *testing.T) {
	admin := Caller{ID: "u1", Roles: map[string]bool{RoleAdmin: true}}
	if !admin.IsAdmin() {
		t.Fatal("ADMIN role should be detected")
	}
	student := Caller{ID: "u1", Roles: map[string]bool{RoleStudent: true}}
	if student.IsAdmin() {
		t.Fatal("HEALTH_USER must not be ADMIN")
	}
}
