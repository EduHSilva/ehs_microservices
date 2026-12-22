package com.edu.silva.study.controllers

import com.edu.silva.study.domain.dto.responses.DailyTaskCompletionDTO
import com.edu.silva.study.domain.dto.responses.DashboardResponseDTO
import com.edu.silva.study.domain.dto.responses.NoteResponseDTO
import com.edu.silva.study.domain.dto.responses.TaskResponseDTO
import com.edu.silva.study.domain.dto.responses.WeeklyProgress
import com.edu.silva.study.infra.exceptions.GlobalExceptionsHandler
import com.edu.silva.study.services.DashboardService
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.test.web.servlet.client.RestTestClient
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import java.time.LocalDate
import java.util.Date
import java.util.UUID

class DashboardControllerTest {

    private lateinit var dashboardService: DashboardService
    private lateinit var dashboardController: DashboardController

    @BeforeEach
    fun setUp() {
        dashboardService = Mockito.mock(DashboardService::class.java)
        dashboardController = DashboardController(dashboardService)
    }

    private fun response() = DashboardResponseDTO(
        weeklyProgress = WeeklyProgress(completed = 2, total = 5),
        tasks = listOf(
            TaskResponseDTO(
                id = UUID.randomUUID(),
                title = "Tarefa",
                type = "UNIQUE",
                status = "DONE",
                dailyCompletions = listOf(DailyTaskCompletionDTO(LocalDate.of(2026, 3, 9)))
            ),
            TaskResponseDTO(title = "Tarefa 2", type = "DAILY", status = "PENDING")
        ),
        notes = listOf(
            NoteResponseDTO(
                id = UUID.randomUUID(),
                folderId = null,
                title = "Nota",
                content = "Conteúdo"
            )
        )
    )

    private fun webClient(): RestTestClient {
        val builder = MockMvcBuilders.standaloneSetup(dashboardController)
        builder.setControllerAdvice(GlobalExceptionsHandler())
        return RestTestClient.bindTo(builder.build()).build()
    }

    @Test
    fun `get delegates to service with user id and wraps response`() {
        val userId = UUID.randomUUID()
        val payload = response()
        Mockito.`when`(dashboardService.get(userId)).thenReturn(payload)

        val body = dashboardController.get(userId).body!!

        assertThat(body.message).isEqualTo("Find all data successfully")
        assertThat(body.data).isSameAs(payload)
        assertThat(body.links).isNull()
        assertThat(body.data.weeklyProgress.completed).isEqualTo(2)
        assertThat(body.data.weeklyProgress.total).isEqualTo(5)
        assertThat(body.data.tasks).hasSize(2)
        assertThat(body.data.notes).hasSize(1)
        Mockito.verify(dashboardService).get(userId)
    }

    @Test
    fun `http get returns dashboard payload for user header`() {
        val userId = UUID.randomUUID()
        val payload = response()
        Mockito.`when`(dashboardService.get(userId)).thenReturn(payload)

        webClient().get().uri("/dashboard")
            .header("X-User-ID", userId.toString())
            .exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Find all data successfully")
            .jsonPath("$.data.weeklyProgress.completed").isEqualTo(2)
            .jsonPath("$.data.weeklyProgress.total").isEqualTo(5)
            .jsonPath("$.data.tasks.length()").isEqualTo(2)
            .jsonPath("$.data.tasks[0].title").isEqualTo("Tarefa")
            .jsonPath("$.data.tasks[0].status").isEqualTo("DONE")
            .jsonPath("$.data.tasks[0].dailyCompletions[0].completionDate").isEqualTo("2026-03-09")
            .jsonPath("$.data.notes.length()").isEqualTo(1)
            .jsonPath("$.data.notes[0].title").isEqualTo("Nota")

        Mockito.verify(dashboardService).get(userId)
    }

    @Test
    fun `http get requires X-User-ID header`() {
        webClient().get().uri("/dashboard")
            .exchange()
            .expectStatus().isBadRequest

        Mockito.verifyNoInteractions(dashboardService)
    }

    @Test
    fun `http get maps unexpected service failure to internal server error`() {
        val userId = UUID.randomUUID()
        Mockito.`when`(dashboardService.get(userId)).thenThrow(RuntimeException("boom"))

        webClient().get().uri("/dashboard")
            .header("X-User-ID", userId.toString())
            .exchange()
            .expectStatus().isEqualTo(500)
            .expectBody()
            .jsonPath("$.message").isEqualTo("Internal server error")
    }
}
