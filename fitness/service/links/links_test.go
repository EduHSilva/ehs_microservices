package links

import (
	"testing"
	"time"

	"health/schemas/link"

	"gorm.io/gorm"
)

func stringPtr(value string) *string {
	return &value
}

func TestCountDistinctActiveStudents(t *testing.T) {
	relations := []link.StudentProfessional{
		// Same student linked to the same professional in both domains counts once.
		{ProfessionalID: "pro-1", StudentID: stringPtr("student-1"), Domain: link.DomainPersonal, Status: link.StatusActive},
		{ProfessionalID: "pro-1", StudentID: stringPtr("student-1"), Domain: link.DomainNutritionist, Status: link.StatusActive},
		// Second active student.
		{ProfessionalID: "pro-1", StudentID: stringPtr("student-2"), Domain: link.DomainPersonal, Status: link.StatusActive},
		// PENDING invitations never count.
		{ProfessionalID: "pro-1", StudentID: stringPtr("student-3"), Domain: link.DomainPersonal, Status: link.StatusPending},
		// Declined, ended and expired links never count.
		{ProfessionalID: "pro-1", StudentID: stringPtr("student-4"), Domain: link.DomainPersonal, Status: link.StatusDeclined},
		{ProfessionalID: "pro-1", StudentID: stringPtr("student-5"), Domain: link.DomainPersonal, Status: link.StatusEnded},
		{ProfessionalID: "pro-1", StudentID: stringPtr("student-6"), Domain: link.DomainPersonal, Status: link.StatusRevoked},
		{ProfessionalID: "pro-1", StudentID: stringPtr("student-7"), Domain: link.DomainPersonal, Status: link.StatusExpired},
		// Soft-deleted rows never count, even with ACTIVE status.
		{Model: gorm.Model{DeletedAt: gorm.DeletedAt{Valid: true, Time: time.Now()}}, ProfessionalID: "pro-1", StudentID: stringPtr("student-8"), Domain: link.DomainPersonal, Status: link.StatusActive},
		// Nil/blank student IDs never count.
		{ProfessionalID: "pro-1", StudentID: nil, Domain: link.DomainPersonal, Status: link.StatusActive},
		{ProfessionalID: "pro-1", StudentID: stringPtr("  "), Domain: link.DomainPersonal, Status: link.StatusActive},
	}

	if count := CountDistinctActiveStudents(relations); count != 2 {
		t.Fatalf("expected 2 distinct active students, got %d", count)
	}
}

func TestCountDistinctActiveStudentsPerProfessional(t *testing.T) {
	// The same student may have a personal trainer and a nutritionist. Each
	// professional counts the student once in their own list.
	personalRelations := []link.StudentProfessional{
		{ProfessionalID: "pro-personal", StudentID: stringPtr("student-1"), Domain: link.DomainPersonal, Status: link.StatusActive},
	}
	nutritionRelations := []link.StudentProfessional{
		{ProfessionalID: "pro-nutrition", StudentID: stringPtr("student-1"), Domain: link.DomainNutritionist, Status: link.StatusActive},
	}
	if count := CountDistinctActiveStudents(personalRelations); count != 1 {
		t.Fatalf("personal trainer should count 1, got %d", count)
	}
	if count := CountDistinctActiveStudents(nutritionRelations); count != 1 {
		t.Fatalf("nutritionist should count 1, got %d", count)
	}

	// A professional with both domains (personal + nutrition for the same
	// student) still counts the student once.
	both := append(personalRelations, link.StudentProfessional{
		ProfessionalID: "pro-personal",
		StudentID:      stringPtr("student-1"),
		Domain:         link.DomainNutritionist,
		Status:         link.StatusActive,
	})
	if count := CountDistinctActiveStudents(both); count != 1 {
		t.Fatalf("same student in both domains for one professional should count 1, got %d", count)
	}
}

func TestCountDistinctActiveStudentsEmpty(t *testing.T) {
	if count := CountDistinctActiveStudents(nil); count != 0 {
		t.Fatalf("expected 0, got %d", count)
	}
}
