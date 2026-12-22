package com.edu.silva.study.infra.config

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.Mockito
import org.springframework.boot.ApplicationArguments
import java.sql.Connection
import java.sql.DatabaseMetaData
import java.sql.SQLException
import java.sql.Statement
import javax.sql.DataSource

class LgpdPurgeInstallerTest {

    private lateinit var dataSource: DataSource
    private lateinit var connection: Connection
    private lateinit var metaData: DatabaseMetaData
    private lateinit var statement: Statement
    private lateinit var args: ApplicationArguments
    private lateinit var installer: LgpdPurgeInstaller

    @BeforeEach
    fun setUp() {
        dataSource = Mockito.mock(DataSource::class.java)
        connection = Mockito.mock(Connection::class.java)
        metaData = Mockito.mock(DatabaseMetaData::class.java)
        statement = Mockito.mock(Statement::class.java)
        args = Mockito.mock(ApplicationArguments::class.java)
        installer = LgpdPurgeInstaller(dataSource)
        Mockito.`when`(dataSource.connection).thenReturn(connection)
        Mockito.`when`(connection.metaData).thenReturn(metaData)
        Mockito.`when`(connection.createStatement()).thenReturn(statement)
    }

    @Test
    fun `run executes purge sql when database is postgres`() {
        Mockito.`when`(metaData.databaseProductName).thenReturn("PostgreSQL 16.2")

        installer.run(args)

        val sqlCaptor = ArgumentCaptor.forClass(String::class.java)
        Mockito.verify(statement).execute(sqlCaptor.capture())
        assertThat(sqlCaptor.value).contains("CREATE OR REPLACE FUNCTION lgpd_purge_user")
        assertThat(sqlCaptor.value).contains("folders")
        assertThat(sqlCaptor.value).contains("flashcards")
        Mockito.verify(statement).close()
        Mockito.verify(connection).close()
        Mockito.verify(dataSource).connection
    }

    @Test
    fun `run matches postgres product name when uppercase`() {
        Mockito.`when`(metaData.databaseProductName).thenReturn("POSTGRESQL")

        installer.run(args)

        val sqlCaptor = ArgumentCaptor.forClass(String::class.java)
        Mockito.verify(statement).execute(sqlCaptor.capture())
        assertThat(sqlCaptor.value).contains("lgpd_purge_user")
        Mockito.verify(statement).close()
        Mockito.verify(connection).close()
    }

    @Test
    fun `run skips sql execution when database is not postgres`() {
        Mockito.`when`(metaData.databaseProductName).thenReturn("H2")

        installer.run(args)

        Mockito.verify(connection, Mockito.never()).createStatement()
        Mockito.verify(dataSource).connection
        Mockito.verify(connection).close()
    }

    @Test
    fun `run skips sql execution when database product name is null`() {
        Mockito.`when`(metaData.databaseProductName).thenReturn(null)

        installer.run(args)

        Mockito.verify(connection, Mockito.never()).createStatement()
        Mockito.verify(connection).close()
    }

    @Test
    fun `run propagates sql failure and closes resources`() {
        Mockito.`when`(metaData.databaseProductName).thenReturn("PostgreSQL")
        Mockito.`when`(statement.execute(Mockito.anyString())).thenThrow(SQLException("falha ao instalar"))

        assertThatThrownBy { installer.run(args) }
            .isInstanceOf(SQLException::class.java)
            .hasMessage("falha ao instalar")

        Mockito.verify(statement).close()
        Mockito.verify(connection).close()
    }
}
