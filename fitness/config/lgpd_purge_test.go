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
