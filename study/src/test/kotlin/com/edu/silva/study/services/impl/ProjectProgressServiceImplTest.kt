package com.edu.silva.study.services.impl

import com.edu.silva.study.domain.dto.responses.TaskResponseDTO
import com.edu.silva.study.domain.entities.Projects
import com.edu.silva.study.domain.entities.ProjectStage
import com.edu.silva.study.domain.enums.ProjectStatus
import com.edu.silva.study.infra.config.RequestTimeZone
import com.edu.silva.study.infra.config.UserContext
import com.edu.silva.study.infra.tasks.TasksClient
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

class ProjectProgressServiceImplTest {

    private lateinit var tasksClient: TasksClient
    private lateinit var service: ProjectProgressServiceImpl
    private lateinit var user: UUID
    private val zone = ZoneId.of("America/Sao_Paulo")

    @BeforeEach
    fun setUp() {
        tasksClient = Mockito.mock(TasksClient::class.java)
        service = ProjectProgressServiceImpl(tasksClient)
        user = UUID.randomUUID()
        UserContext.setUser(user)
        RequestTimeZone.set(zone.id)
    }

    @AfterEach
    fun tearDown() {
        UserContext.clear()
        RequestTimeZone.clear()
    }

    private fun expectedWindow(): Pair<LocalDate, LocalDate> {
        val today = LocalDate.now(zone)
        return LocalDate.of(today.year - 2, 1, 1) to LocalDate.of(today.year + 2, 12, 31)
    }

    private fun stage(done: Boolean) = ProjectStage(name = "Etapa", done = done, userId = user)

    @Test
    fun `progressByProject returns empty map without calling tasks service`() {
        val result = service.progressByProject(emptyList())

        assertThat(result).isEmpty()
        Mockito.verifyNoInteractions(tasksClient)
    }

    @Test
    fun `progressByProject combines stages and tasks grouped by project ignoring deleted`() {
        val projectA = Projects(id = UUID.randomUUID(), title = "A", userId = user, status = ProjectStatus.WORKING)
        val projectB = Projects(id = UUID.randomUUID(), title = "B", userId = user, status = ProjectStatus.WORKING)
        projectA.stages = mutableListOf(stage(true), stage(false))
        projectB.stages = mutableListOf(stage(false))
        val (start, end) = expectedWindow()
        val tasks = listOf(
            TaskResponseDTO(projectId = projectA.id, status = "DONE"),
            TaskResponseDTO(projectId = projectA.id, status = "PENDING"),
            TaskResponseDTO(projectId = projectA.id, status = "DELETED"),
            TaskResponseDTO(projectId = projectB.id, status = "DONE")
        )
        Mockito.`when`(tasksClient.tasksForUser(user, start, end, zone, null)).thenReturn(tasks)

        val result = service.progressByProject(listOf(projectA, projectB))

        // A: 1 de 2 etapas + 1 de 2 tarefas ativas = 2/4 = 50
        assertThat(result[projectA.id]).isEqualTo(50)
        // B: 0 de 1 etapa + 1 de 1 tarefa ativa = 1/2 = 50
        assertThat(result[projectB.id]).isEqualTo(50)
        Mockito.verify(tasksClient).tasksForUser(user, start, end, zone, null)
    }

    @Test
    fun `progressByProject counts project without tasks using only its stages`() {
        val project = Projects(id = UUID.randomUUID(), title = "Sem tarefas", userId = user)
        project.stages = mutableListOf(stage(true), stage(true))
        val (start, end) = expectedWindow()
        Mockito.`when`(tasksClient.tasksForUser(user, start, end, zone, null)).thenReturn(emptyList())

        val result = service.progressByProject(listOf(project))

        assertThat(result[project.id]).isEqualTo(100)
    }

    @Test
    fun `progressByProject falls back to stages when tasks service fails`() {
        val project = Projects(id = UUID.randomUUID(), title = "Projeto", userId = user)
        project.stages = mutableListOf(stage(true), stage(false), stage(false), stage(false))
        val (start, end) = expectedWindow()
        Mockito.`when`(tasksClient.tasksForUser(user, start, end, zone, null))
            .thenThrow(RuntimeException("tasks down"))

        val result = service.progressByProject(listOf(project))

        assertThat(result[project.id]).isEqualTo(25)
    }

    @Test
    fun `progressOf filters tasks by project and deleted status`() {
        val projectId = UUID.randomUUID()
        val otherProject = UUID.randomUUID()
        val stages = listOf(stage(true), stage(false))
        val (start, end) = expectedWindow()
        val tasks = listOf(
            TaskResponseDTO(projectId = projectId, status = "DONE"),
            TaskResponseDTO(projectId = projectId, status = "PENDING"),
            TaskResponseDTO(projectId = projectId, status = "DELETED"),
            TaskResponseDTO(projectId = otherProject, status = "DONE")
        )
        Mockito.`when`(tasksClient.tasksForUser(user, start, end, zone, projectId)).thenReturn(tasks)

        val progress = service.progressOf(projectId, stages)

        // 1 etapa concluída + 1 tarefa concluída / (2 etapas + 2 tarefas ativas) = 2/4
        assertThat(progress).isEqualTo(50)
        Mockito.verify(tasksClient).tasksForUser(user, start, end, zone, projectId)
    }

    @Test
    fun `progressOf returns zero when there are no stages or tasks`() {
        val projectId = UUID.randomUUID()
        val (start, end) = expectedWindow()
        Mockito.`when`(tasksClient.tasksForUser(user, start, end, zone, projectId)).thenReturn(emptyList())

        assertThat(service.progressOf(projectId, emptyList())).isZero()
    }

    @Test
    fun `progressOf falls back to stages when tasks service fails`() {
        val projectId = UUID.randomUUID()
        val (start, end) = expectedWindow()
        Mockito.`when`(tasksClient.tasksForUser(user, start, end, zone, projectId))
            .thenThrow(RuntimeException("timeout"))

        val progress = service.progressOf(projectId, listOf(stage(true)))

        assertThat(progress).isEqualTo(100)
    }
}
