package config

import (
	"crypto/sha256"
	"embed"
	"encoding/hex"
	"fmt"
	"io/fs"
	"path"
	"sort"
	"strings"
	"time"

	"gorm.io/gorm"
)

// Migration files are applied in lexical order (0001, 0002, ...) and recorded in
// schema_migrations. This replaces GORM AutoMigrate: the schema is now owned by
// the versioned SQL files, like Flyway does on the Spring services.
//
//go:embed migrations/*.sql
var migrationFiles embed.FS

const migrationsTable = "schema_migrations"

type appliedMigration struct {
	Version   string    `gorm:"primaryKey;size:255"`
	Checksum  string    `gorm:"size:64;not null"`
	AppliedAt time.Time `gorm:"not null"`
}

func (appliedMigration) TableName() string {
	return migrationsTable
}

func runMigrations(db *gorm.DB) error {
	createTable := `CREATE TABLE IF NOT EXISTS ` + migrationsTable + ` (
		version    varchar(255) PRIMARY KEY,
		checksum   varchar(64) NOT NULL,
		applied_at timestamptz NOT NULL
	)`
	if err := db.Exec(createTable).Error; err != nil {
		return fmt.Errorf("create %s: %w", migrationsTable, err)
	}

	entries, err := fs.Glob(migrationFiles, "migrations/*.sql")
	if err != nil {
		return fmt.Errorf("list migrations: %w", err)
	}
	sort.Strings(entries)

	var applied []appliedMigration
	if err := db.Find(&applied).Error; err != nil {
		return fmt.Errorf("read %s: %w", migrationsTable, err)
	}
	checksums := make(map[string]string, len(applied))
	for _, migration := range applied {
		checksums[migration.Version] = migration.Checksum
	}

	for _, entry := range entries {
		version := strings.TrimSuffix(path.Base(entry), ".sql")
		content, err := migrationFiles.ReadFile(entry)
		if err != nil {
			return fmt.Errorf("read migration %s: %w", version, err)
		}
		sum := sha256.Sum256(content)
		checksum := hex.EncodeToString(sum[:])

		if known, ok := checksums[version]; ok {
			if known != checksum {
				return fmt.Errorf("migration %s was modified after being applied (checksum mismatch)", version)
			}
			continue
		}

		logger.InfoF("applying migration %s", version)
		err = db.Transaction(func(tx *gorm.DB) error {
			for _, statement := range splitSQLStatements(string(content)) {
				if err := tx.Exec(statement).Error; err != nil {
					return err
				}
			}
			return tx.Create(&appliedMigration{
				Version:   version,
				Checksum:  checksum,
				AppliedAt: time.Now().UTC(),
			}).Error
		})
		if err != nil {
			return fmt.Errorf("apply migration %s: %w", version, err)
		}
	}

	return nil
}

// splitSQLStatements breaks a migration file into single statements, respecting
// line comments, block comments, single-quoted strings and dollar-quoted bodies
// (needed by functions written as $$ ... $$).
func splitSQLStatements(script string) []string {
	var statements []string
	var current strings.Builder

	const (
		normal = iota
		lineComment
		blockComment
		singleQuote
		dollarQuote
	)

	state := normal
	var dollarTag string
	runes := []rune(script)

	for i := 0; i < len(runes); i++ {
		ch := runes[i]
		next := func(offset int) rune {
			if i+offset < len(runes) {
				return runes[i+offset]
			}
			return 0
		}

		switch state {
		case normal:
			switch {
			case ch == '-' && next(1) == '-':
				state = lineComment
				i++
			case ch == '/' && next(1) == '*':
				state = blockComment
				i++
			case ch == '\'':
				state = singleQuote
				current.WriteRune(ch)
			case ch == '$':
				if tag, length, ok := readDollarTag(runes[i:]); ok {
					state = dollarQuote
					dollarTag = tag
					current.WriteString(tag)
					i += length - 1
				} else {
					current.WriteRune(ch)
				}
			case ch == ';':
				if statement := strings.TrimSpace(current.String()); statement != "" {
					statements = append(statements, statement)
				}
				current.Reset()
			default:
				current.WriteRune(ch)
			}
		case lineComment:
			if ch == '\n' {
				state = normal
				current.WriteRune(ch)
			}
		case blockComment:
			if ch == '*' && next(1) == '/' {
				state = normal
				i++
			}
		case singleQuote:
			current.WriteRune(ch)
			if ch == '\'' {
				if next(1) == '\'' {
					current.WriteRune(next(1))
					i++
				} else {
					state = normal
				}
			}
		case dollarQuote:
			if ch == '$' {
				if strings.HasPrefix(string(runes[i:]), dollarTag) {
					current.WriteString(dollarTag)
					i += len([]rune(dollarTag)) - 1
					state = normal
					continue
				}
			}
			current.WriteRune(ch)
		}
	}

	if statement := strings.TrimSpace(current.String()); statement != "" {
		statements = append(statements, statement)
	}
	return statements
}

// readDollarTag recognizes Postgres dollar-quote openers such as $$ or $fn$.
func readDollarTag(runes []rune) (tag string, length int, ok bool) {
	if len(runes) < 2 || runes[0] != '$' {
		return "", 0, false
	}
	for i := 1; i < len(runes); i++ {
		switch {
		case runes[i] == '$':
			return string(runes[:i+1]), i + 1, true
		case (runes[i] >= 'a' && runes[i] <= 'z') ||
			(runes[i] >= 'A' && runes[i] <= 'Z') ||
			(runes[i] >= '0' && runes[i] <= '9') ||
			runes[i] == '_':
			continue
		default:
			return "", 0, false
		}
	}
	return "", 0, false
}
