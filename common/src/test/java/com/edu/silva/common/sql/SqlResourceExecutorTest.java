package com.edu.silva.common.sql;

import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SqlResourceExecutorTest {

    @Test
    void shouldReadExistingResource() throws IOException {
        assertThat(SqlResourceExecutor.readResource("sql/test-script.sql"))
                .isEqualTo("SELECT 1;");
    }

    @Test
    void shouldFailWhenResourceDoesNotExist() {
        assertThatThrownBy(() -> SqlResourceExecutor.readResource("sql/missing.sql"))
                .isInstanceOf(IOException.class)
                .hasMessage("SQL resource not found: sql/missing.sql");
    }

    @Test
    void shouldFallbackToOwnClassLoaderWhenContextClassLoaderCannotFindResource() throws IOException {
        ClassLoader original = Thread.currentThread().getContextClassLoader();
        try {
            Thread.currentThread().setContextClassLoader(new ClassLoader(null) {
            });

            assertThat(SqlResourceExecutor.readResource("sql/test-script.sql"))
                    .isEqualTo("SELECT 1;");
        } finally {
            Thread.currentThread().setContextClassLoader(original);
        }
    }

    @Test
    void shouldExecuteResourceWhenDatabaseIsPostgres() throws SQLException, IOException {
        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        Statement statement = mock(Statement.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.getMetaData()).thenReturn(metaData);
        when(metaData.getDatabaseProductName()).thenReturn("PostgreSQL 16.2");
        when(connection.createStatement()).thenReturn(statement);

        boolean executed = SqlResourceExecutor.executeIfPostgres(dataSource, "sql/test-script.sql");

        assertThat(executed).isTrue();
        verify(statement).execute("SELECT 1;");
        verify(statement).close();
        verify(connection).close();
    }

    @Test
    void shouldMatchPostgresProductNameIgnoringCase() throws SQLException, IOException {
        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        Statement statement = mock(Statement.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.getMetaData()).thenReturn(metaData);
        when(metaData.getDatabaseProductName()).thenReturn("POSTGRESQL");
        when(connection.createStatement()).thenReturn(statement);

        boolean executed = SqlResourceExecutor.executeIfPostgres(dataSource, "sql/test-script.sql");

        assertThat(executed).isTrue();
        verify(statement).execute("SELECT 1;");
    }

    @Test
    void shouldSkipExecutionWhenDatabaseIsNotPostgres() throws SQLException, IOException {
        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.getMetaData()).thenReturn(metaData);
        when(metaData.getDatabaseProductName()).thenReturn("H2");

        boolean executed = SqlResourceExecutor.executeIfPostgres(
                dataSource, "sql/does-not-exist.sql");

        assertThat(executed).isFalse();
        verify(connection, never()).createStatement();
        verify(connection).close();
    }

    @Test
    void shouldSkipExecutionWhenProductNameIsNull() throws SQLException, IOException {
        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.getMetaData()).thenReturn(metaData);
        when(metaData.getDatabaseProductName()).thenReturn(null);

        boolean executed = SqlResourceExecutor.executeIfPostgres(dataSource, "sql/test-script.sql");

        assertThat(executed).isFalse();
        verify(connection, never()).createStatement();
        verify(connection).close();
    }
}
