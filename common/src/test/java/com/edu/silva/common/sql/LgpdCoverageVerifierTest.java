package com.edu.silva.common.sql;

import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LgpdCoverageVerifierTest {

    private record Db(DataSource dataSource, Connection connection, DatabaseMetaData metaData) {
    }

    @Test
    void shouldReportMissingCoveredListWithoutTouchingDatabase() throws Exception {
        DataSource dataSource = mock(DataSource.class);

        List<String> problems = LgpdCoverageVerifier.verify(
                dataSource, "sql/lgpd-no-covered.sql", Set.of());

        assertThat(problems)
                .containsExactly("não foi possível ler v_covered em sql/lgpd-no-covered.sql");
        verify(dataSource, never()).getConnection();
    }

    @Test
    void shouldReportMissingOwnerColumnsWithoutTouchingDatabase() throws Exception {
        DataSource dataSource = mock(DataSource.class);

        List<String> problems = LgpdCoverageVerifier.verify(
                dataSource, "sql/lgpd-no-owner.sql", Set.of());

        assertThat(problems)
                .containsExactly("não foi possível ler a lista de colunas de dono em sql/lgpd-no-owner.sql");
        verify(dataSource, never()).getConnection();
    }

    @Test
    void shouldPropagateErrorWhenResourceDoesNotExist() {
        DataSource dataSource = mock(DataSource.class);

        assertThatThrownBy(() -> LgpdCoverageVerifier.verify(
                dataSource, "sql/missing.sql", Set.of()))
                .isInstanceOf(IOException.class)
                .hasMessage("SQL resource not found: sql/missing.sql");
    }

    @Test
    void shouldReturnNoProblemsForUnsupportedDatabaseProduct() throws Exception {
        Db db = db("MySQL", "public",
                new String[]{"users", "payments"}, Map.of(), Map.of());

        List<String> problems = LgpdCoverageVerifier.verify(
                db.dataSource(), "sql/lgpd-covered.sql", Set.of());

        assertThat(problems).isEmpty();
        verify(db.connection()).close();
        verify(db.metaData(), never()).getTables(any(), any(), any(), any());
    }

    @Test
    void shouldReturnNoProblemsWhenProductNameIsNull() throws Exception {
        Db db = db(null, null,
                new String[]{"users", "payments"}, Map.of(), Map.of());

        List<String> problems = LgpdCoverageVerifier.verify(
                db.dataSource(), "sql/lgpd-covered.sql", Set.of());

        assertThat(problems).isEmpty();
        verify(db.connection()).close();
        verify(db.connection(), never()).getSchema();
    }

    @Test
    void shouldUsePublicSchemaFallbackForH2() throws Exception {
        Db db = db("H2", null,
                new String[]{"users", "payments"}, Map.of(), Map.of());

        List<String> problems = LgpdCoverageVerifier.verify(
                db.dataSource(), "sql/lgpd-covered.sql", Set.of());

        assertThat(problems).isEmpty();
        verify(db.metaData()).getTables(isNull(), eq("PUBLIC"), eq("%"), any());
        verify(db.connection()).close();
    }

    @Test
    void shouldUsePublicSchemaFallbackForPostgres() throws Exception {
        Db db = db("PostgreSQL 16", null,
                new String[]{"users", "payments"}, Map.of(), Map.of());

        List<String> problems = LgpdCoverageVerifier.verify(
                db.dataSource(), "sql/lgpd-covered.sql", Set.of());

        assertThat(problems).isEmpty();
        verify(db.metaData()).getTables(isNull(), eq("public"), eq("%"), any());
    }

    @Test
    void shouldUseSchemaProvidedByConnection() throws Exception {
        Db db = db("PostgreSQL 16", "custom_schema",
                new String[]{"users", "payments"}, Map.of(), Map.of());

        List<String> problems = LgpdCoverageVerifier.verify(
                db.dataSource(), "sql/lgpd-covered.sql", Set.of());

        assertThat(problems).isEmpty();
        verify(db.metaData()).getTables(isNull(), eq("custom_schema"), eq("%"), any());
    }

    @Test
    void shouldFlagUncoveredTableWithOwnerColumnAndIgnoreFlywayTable() throws Exception {
        Db db = db("H2", "PUBLIC",
                new String[]{"users", "payments", "invoices", "flyway_schema_history"},
                Map.of(
                        "invoices", new String[]{"id", "user_id"},
                        "flyway_schema_history", new String[]{"user_id"}),
                Map.of());

        List<String> problems = LgpdCoverageVerifier.verify(
                db.dataSource(), "sql/lgpd-covered.sql", Set.of());

        assertThat(problems).containsExactly(
                "tabela invoices tem coluna de dono user_id e não está coberta por lgpd_purge_user");
    }

    @Test
    void shouldFlagUncoveredTableReferencingCoveredTableByForeignKey() throws Exception {
        Db db = db("H2", "PUBLIC",
                new String[]{"users", "payments", "invoices"},
                Map.of(),
                Map.of("invoices", new String[]{"users"}));

        List<String> problems = LgpdCoverageVerifier.verify(
                db.dataSource(), "sql/lgpd-covered.sql", Set.of());

        assertThat(problems).containsExactly(
                "tabela invoices referencia a tabela coberta users por FK e não está coberta por lgpd_purge_user");
    }

    @Test
    void shouldFlagCoveredTableMissingFromSchema() throws Exception {
        Db db = db("H2", "PUBLIC",
                new String[]{"users"}, Map.of(), Map.of());

        List<String> problems = LgpdCoverageVerifier.verify(
                db.dataSource(), "sql/lgpd-covered.sql", Set.of());

        assertThat(problems).containsExactly(
                "tabela coberta payments não existe no schema (renomeada ou removida?)");
    }

    @Test
    void shouldTreatExtraCoveredTablesAsCovered() throws Exception {
        Db db = db("H2", null,
                new String[]{"users"},
                Map.of("users", new String[]{"user_id"}),
                Map.of());

        List<String> problems = LgpdCoverageVerifier.verify(
                db.dataSource(), "sql/lgpd-no-covered.sql", Set.of("users"));

        assertThat(problems).isEmpty();
    }

    @Test
    void shouldFlagExtraCoveredTableMissingFromSchema() throws Exception {
        Db db = db("H2", null,
                new String[]{"users", "payments"}, Map.of(), Map.of());

        List<String> problems = LgpdCoverageVerifier.verify(
                db.dataSource(), "sql/lgpd-covered.sql", Set.of("ghost"));

        assertThat(problems).containsExactly(
                "tabela coberta ghost não existe no schema (renomeada ou removida?)");
    }

    @Test
    void shouldNormalizeCoveredAndOwnerNamesToLowerCase() throws Exception {
        Db db = db("H2", null,
                new String[]{"users", "payments"}, Map.of(), Map.of());

        List<String> problems = LgpdCoverageVerifier.verify(
                db.dataSource(), "sql/lgpd-uppercase.sql", Set.of());

        assertThat(problems).isEmpty();
    }

    @Test
    void shouldNotFlagUncoveredTableWithoutOwnerColumnsOrForeignKeys() throws Exception {
        Db db = db("H2", null,
                new String[]{"users", "payments", "audit_logs"},
                Map.of("audit_logs", new String[]{"id", "message"}),
                Map.of());

        List<String> problems = LgpdCoverageVerifier.verify(
                db.dataSource(), "sql/lgpd-covered.sql", Set.of());

        assertThat(problems).isEmpty();
    }

    @Test
    void shouldReportBothOwnerColumnAndForeignKeyProblemsForSameTable() throws Exception {
        Db db = db("H2", null,
                new String[]{"users", "payments", "invoices"},
                Map.of("invoices", new String[]{"id", "owner_id"}),
                Map.of("invoices", new String[]{"users"}));

        List<String> problems = LgpdCoverageVerifier.verify(
                db.dataSource(), "sql/lgpd-covered.sql", Set.of());

        assertThat(problems).containsExactly(
                "tabela invoices tem coluna de dono owner_id e não está coberta por lgpd_purge_user",
                "tabela invoices referencia a tabela coberta users por FK e não está coberta por lgpd_purge_user");
    }

    private Db db(String product, String schema, String[] tables,
                  Map<String, String[]> columns, Map<String, String[]> parents)
            throws SQLException {
        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.getMetaData()).thenReturn(metaData);
        when(metaData.getDatabaseProductName()).thenReturn(product);
        when(connection.getSchema()).thenReturn(schema);
        ResultSet tablesResultSet = resultSet("TABLE_NAME", tables);
        when(metaData.getTables(any(), any(), any(), any())).thenReturn(tablesResultSet);
        when(metaData.getColumns(any(), any(), any(), any())).thenAnswer(invocation -> {
            String table = invocation.getArgument(2);
            return resultSet("COLUMN_NAME", columns.getOrDefault(table, new String[0]));
        });
        when(metaData.getImportedKeys(any(), any(), any())).thenAnswer(invocation -> {
            String table = invocation.getArgument(2);
            return resultSet("PKTABLE_NAME", parents.getOrDefault(table, new String[0]));
        });
        return new Db(dataSource, connection, metaData);
    }

    private ResultSet resultSet(String column, String... values) throws SQLException {
        ResultSet resultSet = mock(ResultSet.class);
        Iterator<String> iterator = Arrays.asList(values).iterator();
        when(resultSet.next()).thenAnswer(invocation -> iterator.hasNext());
        when(resultSet.getString(column)).thenAnswer(invocation -> iterator.next());
        return resultSet;
    }
}
