package users

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"testing"
	"time"
)

func TestListByRoleCachesAndSendsInternalToken(t *testing.T) {
	calls := 0
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		calls++
		if r.URL.Path != "/internal/profiles/by-role" {
			t.Errorf("path inesperado: %s", r.URL.Path)
		}
		if got := r.URL.Query().Get("role"); got != "HEALTH_PERSONAL" {
			t.Errorf("role inesperado: %q", got)
		}
		if got := r.Header.Get(internalTokenHeader); got != "secret" {
			t.Errorf("token interno inesperado: %q", got)
		}
		_ = json.NewEncoder(w).Encode(map[string]any{
			"message": "ok",
			"data": []Profile{{
				ID:       "p1",
				Username: "Ana",
				Roles:    []string{"HEALTH_PERSONAL"},
				Status:   "OK",
			}},
		})
	}))
	defer server.Close()

	client := newClient(server.URL, "secret", server.Client())
	first, err := client.listByRole("HEALTH_PERSONAL")
	if err != nil {
		t.Fatalf("primeira chamada falhou: %v", err)
	}
	if len(first) != 1 || first[0].ID != "p1" {
		t.Fatalf("perfis inesperados: %+v", first)
	}
	first[0].Username = "mutado"

	second, err := client.listByRole("HEALTH_PERSONAL")
	if err != nil {
		t.Fatalf("segunda chamada falhou: %v", err)
	}
	if calls != 1 {
		t.Fatalf("cache não foi usado: %d chamadas", calls)
	}
	if second[0].Username != "Ana" {
		t.Fatalf("cache devolveu valor mutado por fora: %+v", second)
	}
}

func TestListByRoleRefetchesAfterExpiry(t *testing.T) {
	calls := 0
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		calls++
		_ = json.NewEncoder(w).Encode(map[string]any{"message": "ok", "data": []Profile{}})
	}))
	defer server.Close()

	client := newClient(server.URL, "", server.Client())
	if _, err := client.listByRole("HEALTH_NUTRITIONIST"); err != nil {
		t.Fatalf("primeira chamada falhou: %v", err)
	}

	client.mu.Lock()
	entry := client.roleCache["HEALTH_NUTRITIONIST"]
	entry.expires = time.Now().Add(-time.Second)
	client.roleCache["HEALTH_NUTRITIONIST"] = entry
	client.mu.Unlock()

	if _, err := client.listByRole("HEALTH_NUTRITIONIST"); err != nil {
		t.Fatalf("segunda chamada falhou: %v", err)
	}
	if calls != 2 {
		t.Fatalf("esperava nova consulta após expirar, chamadas: %d", calls)
	}
}

func TestListByRoleErrorsAreNotCached(t *testing.T) {
	calls := 0
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		calls++
		if calls == 1 {
			w.WriteHeader(http.StatusInternalServerError)
			return
		}
		_ = json.NewEncoder(w).Encode(map[string]any{
			"message": "ok",
			"data":    []Profile{{ID: "p1", Username: "Ana", Status: "OK"}},
		})
	}))
	defer server.Close()

	client := newClient(server.URL, "", server.Client())
	if _, err := client.listByRole("HEALTH_PERSONAL"); err == nil {
		t.Fatal("primeira chamada deveria falhar")
	}
	profiles, err := client.listByRole("HEALTH_PERSONAL")
	if err != nil {
		t.Fatalf("segunda chamada falhou: %v", err)
	}
	if calls != 2 || len(profiles) != 1 {
		t.Fatalf("esperava nova consulta e 1 perfil; chamadas=%d perfis=%+v", calls, profiles)
	}
}

func TestListByRoleEmptyAndBlankRole(t *testing.T) {
	calls := 0
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		calls++
		_, _ = w.Write([]byte(`{"message":"ok","data":null}`))
	}))
	defer server.Close()

	client := newClient(server.URL, "", server.Client())
	blank, err := client.listByRole("   ")
	if err != nil {
		t.Fatalf("role vazia falhou: %v", err)
	}
	if blank == nil || len(blank) != 0 || calls != 0 {
		t.Fatalf("role vazia não deve consultar o serviço: %+v calls=%d", blank, calls)
	}

	empty, err := client.listByRole("HEALTH_PERSONAL")
	if err != nil {
		t.Fatalf("resposta nula falhou: %v", err)
	}
	if empty == nil || len(empty) != 0 {
		t.Fatalf("resposta nula deveria devolver slice vazio, veio %#v", empty)
	}
}
