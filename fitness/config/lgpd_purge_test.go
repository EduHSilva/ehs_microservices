package config

import (
	"os"
	"reflect"
	"regexp"
	"testing"

	"gorm.io/gorm/schema"
)

var (
	coveredPattern = regexp.MustCompile(`(?s)v_covered\s+(?:text\[\]\s*)?:?=\s*ARRAY\s*\[(.*?)\]`)
	quotedPattern  = regexp.MustCompile(`'([^']+)'`)
)

func TestLgpdPurgeCoversModels(t *testing.T) {
	content, err := os.ReadFile("lgpd_purge.sql")
	if err != nil {
		t.Fatalf("ler lgpd_purge.sql: %v", err)
	}
	covered := quotedGroup(coveredPattern, string(content))
	if len(covered) == 0 {
		t.Fatal("v_covered não encontrado em lgpd_purge.sql")
	}

	catalogs := map[string]bool{"exercises": true}
	naming := schema.NamingStrategy{}
	modelTables := map[string]bool{}

	for _, model := range domainModels {
		typ := reflect.TypeOf(model).Elem()
		table := naming.TableName(typ.Name())
		modelTables[table] = true
		if catalogs[table] {
			continue
		}
		if !covered[table] {
			t.Errorf("tabela %s (model %s) não está coberta por lgpd_purge_user; atualize lgpd_purge.sql", table, typ.Name())
		}
	}

	for table := range covered {
		if !modelTables[table] {
			t.Errorf("tabela coberta %s não corresponde a nenhum model GORM; renomeou ou removeu?", table)
		}
	}
	// Catálogo global de exercícios nunca pode ser apagado.
	for table := range catalogs {
		if !covered[table] {
			t.Errorf("catálogo global %s deve constar em v_covered (ignorado pelo drift check)", table)
		}
		deletePattern := regexp.MustCompile(`(?i)delete\s+from\s+` + table + `\b`)
		if deletePattern.MatchString(string(content)) {
			t.Errorf("lgpd_purge.sql não pode apagar o catálogo global %s", table)
		}
	}

	// Em foods só a biblioteca pessoal (author_id = p_user_id) pode ser apagada;
	// o catálogo global (author_id nulo) precisa ficar intacto.
	foodDeletePattern := regexp.MustCompile(`(?i)delete\s+from\s+foods\b`)
	foodDeletes := foodDeletePattern.FindAllString(string(content), -1)
	if len(foodDeletes) != 1 {
		t.Errorf("lgpd_purge.sql deve ter exatamente um DELETE FROM foods (biblioteca pessoal), encontrou %d", len(foodDeletes))
	}
	foodScopedDelete := regexp.MustCompile(`(?i)delete\s+from\s+foods\s+where\s+author_id\s*=\s*p_user_id\s*;`)
	if !foodScopedDelete.MatchString(string(content)) {
		t.Error("lgpd_purge.sql deve apagar apenas foods da biblioteca pessoal (WHERE author_id = p_user_id)")
	}
	if !covered["foods"] {
		t.Error("tabela foods deve continuar em v_covered")
	}
}

func quotedGroup(pattern *regexp.Regexp, sql string) map[string]bool {
	values := map[string]bool{}
	match := pattern.FindStringSubmatch(sql)
	if match == nil {
		return values
	}
	for _, quoted := range quotedPattern.FindAllStringSubmatch(match[1], -1) {
		values[quoted[1]] = true
	}
	return values
}

func TestLgpdPurgeCoversLibraryTemplates(t *testing.T) {
	content, err := os.ReadFile("lgpd_purge.sql")
	if err != nil {
		t.Fatalf("ler lgpd_purge.sql: %v", err)
	}
	sql := string(content)
	covered := quotedGroup(coveredPattern, sql)

	// The four library tables must be listed in v_covered; otherwise the
	// function's schema drift check (author_id columns / FK children) would fail
	// on a real database.
	libraryTables := []string{
		"workout_template_exercises",
		"workout_templates",
		"meal_template_foods",
		"meal_templates",
	}
	for _, table := range libraryTables {
		if !covered[table] {
			t.Errorf("tabela %s da biblioteca deve constar em v_covered", table)
		}
		deletePattern := regexp.MustCompile(`(?i)delete\s+from\s+` + table + `\b`)
		if !deletePattern.MatchString(sql) {
			t.Errorf("lgpd_purge.sql deve conter DELETE FROM %s", table)
		}
		countPattern := regexp.MustCompile(`INSERT INTO _lgpd_purge_counts VALUES \('` + table + `'`)
		if !countPattern.MatchString(sql) {
			t.Errorf("lgpd_purge.sql deve registrar a contagem de %s em _lgpd_purge_counts", table)
		}
	}

	// Child rows must be purged through their parent template owned by the
	// user, and the parent delete must be scoped by author_id = p_user_id.
	childScope := map[string]string{
		"workout_template_exercises": `template_id IN \(\s*SELECT id FROM workout_templates WHERE author_id = p_user_id\s*\)`,
		"meal_template_foods":        `template_id IN \(\s*SELECT id FROM meal_templates WHERE author_id = p_user_id\s*\)`,
		"workout_templates":          `author_id = p_user_id`,
		"meal_templates":             `author_id = p_user_id`,
	}
	for table, scope := range childScope {
		pattern := regexp.MustCompile(`(?is)delete\s+from\s+` + table + `\s+where\s+` + scope + `\s*;`)
		if !pattern.MatchString(sql) {
			t.Errorf("DELETE FROM %s deve ser escopado ao dono: %s", table, scope)
		}
	}

	// Order matters: children before parents, and templates before foods because
	// meal_template_foods references foods.
	positionOf := func(pattern string) int {
		index := regexp.MustCompile(pattern).FindStringIndex(sql)
		if index == nil {
			return -1
		}
		return index[0]
	}
	order := []string{
		`(?i)delete\s+from\s+workout_template_exercises\b`,
		`(?i)delete\s+from\s+workout_templates\b`,
		`(?i)delete\s+from\s+meal_template_foods\b`,
		`(?i)delete\s+from\s+meal_templates\b`,
		`(?i)delete\s+from\s+foods\b`,
	}
	previous := -1
	previousPattern := ""
	for _, pattern := range order {
		position := positionOf(pattern)
		if position < 0 {
			t.Fatalf("padrão não encontrado no SQL: %s", pattern)
		}
		if position <= previous {
			t.Errorf("ordem de exclusão inválida: %s deveria vir depois de %s", pattern, previousPattern)
		}
		previous = position
		previousPattern = pattern
	}

	// Deleting personal templates must not touch the global catalogs: exercises
	// is never deleted and foods is only deleted for the user's own library.
	if regexp.MustCompile(`(?i)delete\s+from\s+exercises\b`).MatchString(sql) {
		t.Error("lgpd_purge.sql não pode apagar o catálogo global exercises")
	}
	foodDeletes := regexp.MustCompile(`(?i)delete\s+from\s+foods\b`).FindAllString(sql, -1)
	if len(foodDeletes) != 1 {
		t.Errorf("expected exactly one DELETE FROM foods, found %d", len(foodDeletes))
	}
	if !regexp.MustCompile(`(?i)delete\s+from\s+foods\s+where\s+author_id\s*=\s*p_user_id\s*;`).MatchString(sql) {
		t.Error("DELETE FROM foods deve manter o catálogo global (WHERE author_id = p_user_id)")
	}

	// Catalog models must still be registered in domainModels so the drift test
	// above keeps protecting them.
	modelTables := map[string]bool{}
	naming := schema.NamingStrategy{}
	for _, model := range domainModels {
		typ := reflect.TypeOf(model).Elem()
		modelTables[naming.TableName(typ.Name())] = true
	}
	for _, table := range append(libraryTables, "exercises", "foods") {
		if !modelTables[table] {
			t.Errorf("tabela %s deve estar registrada em domainModels", table)
		}
	}
}
