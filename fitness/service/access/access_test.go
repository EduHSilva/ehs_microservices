package access

import (
	"net/http"
	"testing"

	"health/helper"
)

func TestOwnTargetAcceptsTheCaller(t *testing.T) {
	caller := helper.Caller{ID: "student-1", Roles: map[string]bool{helper.RoleStudent: true}}

	for _, requested := range []string{"", "  ", "student-1"} {
		got, denied := OwnTarget(caller, requested)
		if denied != nil {
			t.Fatalf("OwnTarget(%q) negado inesperadamente", requested)
		}
		if got != "student-1" {
			t.Fatalf("OwnTarget(%q) = %q, esperado o próprio aluno", requested, got)
		}
	}
}

func TestOwnTargetRejectsAnotherStudent(t *testing.T) {
	personal := helper.Caller{
		ID:    "personal-1",
		Roles: map[string]bool{helper.RoleStudent: true, helper.RolePersonal: true},
	}

	_, denied := OwnTarget(personal, "student-2")
	if denied == nil {
		t.Fatal("profissional não pode gravar registro de outro aluno")
	}
	if denied.Status != http.StatusForbidden {
		t.Fatalf("esperava 403, veio %d", denied.Status)
	}
}
