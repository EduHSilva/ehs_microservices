package com.edu.silva.study.services.impl

import com.edu.silva.common.DefaultResponse
import com.edu.silva.common.PageResponse
import com.edu.silva.study.domain.dto.responses.DailyTaskCompletionDTO
import com.edu.silva.study.domain.dto.responses.TaskResponseDTO
import com.edu.silva.study.domain.entities.Folder
import com.edu.silva.study.domain.entities.Notes
import com.edu.silva.study.infra.config.RequestTimeZone
import com.edu.silva.study.infra.config.UserContext
import com.edu.silva.study.repositories.NotesRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.test.util.ReflectionTestUtils
import org.springframework.web.client.RestClient
import org.springframework.web.util.UriBuilder
import org.springframework.web.util.UriComponentsBuilder
import java.lang.reflect.Proxy
import java.net.URI
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.util.Date
import java.util.UUID
import java.util.function.Function

class DashboardServiceImplTest {

    private lateinit var notesRepository: NotesRepository
    private lateinit var service: DashboardServiceImpl
    private lateinit var user: UUID
    private val zone = ZoneId.of("UTC")

    @BeforeEach
    fun setUp() {
        notesRepository = Mockito.mock(NotesRepository::class.java)
        user = UUID.randomUUID()
        UserContext.setUser(user)
        RequestTimeZone.set(zone.id)
        service = DashboardServiceImpl(notesRepository, "http://tasks.invalid")
    }

    @AfterEach
    fun tearDown() {
        UserContext.clear()
        RequestTimeZone.clear()
    }

    private class FakeClient(val body: Any?, val failOnGet: Boolean = false) {
        val headers = mutableListOf<Pair<String, String?>>()
        var uri: URI? = null
        lateinit var client: RestClient
    }

    private fun fakeTasksClient(body: Any?, failOnGet: Boolean = false): FakeClient {
        val fake = FakeClient(body, failOnGet)
        val responseProxy = Proxy.newProxyInstance(
            RestClient::class.java.classLoader,
            arrayOf(RestClient.ResponseSpec::class.java)
        ) { proxy, method, args ->
            when (method.name) {
                "body" -> body
                "toString" -> "ResponseSpec"
                "hashCode" -> System.identityHashCode(proxy)
                "equals" -> proxy === args?.get(0)
                else -> null
            }
        }
        val chainProxy = Proxy.newProxyInstance(
            RestClient::class.java.classLoader,
            arrayOf(RestClient.RequestHeadersUriSpec::class.java)
        ) { proxy, method, args ->
            when (method.name) {
                "uri" -> {
                    val argument = args?.get(0)
                    if (argument is Function<*, *>) {
                        @Suppress("UNCHECKED_CAST")
                        val fn = argument as Function<UriBuilder, URI>
                        fake.uri = fn.apply(UriComponentsBuilder.fromUriString("http://tasks"))
                    }
                    proxy
                }
                "header" -> {
                    val name = args?.get(0) as String
                    val values = args?.get(1) as? Array<*>
                    fake.headers.add(name to values?.joinToString(",") { it.toString() })
                    proxy
                }
                "retrieve" -> responseProxy
                "toString" -> "Chain"
                "hashCode" -> System.identityHashCode(proxy)
                "equals" -> proxy === args?.get(0)
                else -> proxy
            }
        }
        fake.client = Proxy.newProxyInstance(
            RestClient::class.java.classLoader,
            arrayOf(RestClient::class.java)
        ) { proxy, method, args ->
            when (method.name) {
                "get" -> if (failOnGet) throw RuntimeException("tasks down") else chainProxy
                "toString" -> "RestClient"
                "hashCode" -> System.identityHashCode(proxy)
                "equals" -> proxy === args?.get(0)
                else -> null
            }
        } as RestClient
        return fake
    }

    private fun responseWithTasks(tasks: List<TaskResponseDTO>): DefaultResponse<PageResponse<TaskResponseDTO>> {
        val pageResponse = PageResponse<TaskResponseDTO>().apply {
            total = tasks.size.toLong()
            this.page = 0
            this.size = 1000
            items = tasks
        }
        val response: DefaultResponse<PageResponse<TaskResponseDTO>> =
            DefaultResponse("Find all data successfully", pageResponse)
        return response
    }

    private fun dateOf(day: LocalDate): Date = Date.from(day.atStartOfDay(zone).toInstant())

    private fun task(
        type: String = "UNIQUE",
        status: String? = "PENDING",
        start: LocalDate? = null,
        end: LocalDate? = null,
        completions: List<LocalDate?>? = null
    ): TaskResponseDTO = TaskResponseDTO(
        type = type,
        status = status,
        startDate = start?.let { dateOf(it) },
        endDate = end?.let { dateOf(it) },
        dailyCompletions = completions?.map { DailyTaskCompletionDTO(it) }
    )

    private fun monday(): LocalDate = LocalDate.now(zone).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    @Test
    fun `get maps notes and passes user and timezone to tasks service`() {
        val folder = Folder(id = UUID.randomUUID(), name = "Pasta", userId = user)
        val noteWithFolder = Notes(
            id = UUID.randomUUID(), title = "N1", content = "C1", folder = folder, userId = user
        )
        val noteWithoutFolder = Notes(
            id = UUID.randomUUID(), title = "N2", content = "C2", folder = null, userId = user
        )
        Mockito.`when`(notesRepository.findTop5ByUserIdOrderByCreatedDateDesc(user))
            .thenReturn(listOf(noteWithFolder, noteWithoutFolder))
        val fake = fakeTasksClient(responseWithTasks(emptyList()))
        ReflectionTestUtils.setField(service, "tasksClient", fake.client)

        val response = service.get(user)

        assertThat(response.notes).hasSize(2)
        assertThat(response.notes[0].id).isEqualTo(noteWithFolder.id)
        assertThat(response.notes[0].folderId).isEqualTo(folder.id)
        assertThat(response.notes[0].title).isEqualTo("N1")
        assertThat(response.notes[0].content).isEqualTo("C1")
        assertThat(response.notes[1].folderId).isNull()
        assertThat(response.tasks).isEmpty()
        assertThat(response.weeklyProgress.completed).isZero()
        assertThat(response.weeklyProgress.total).isZero()
        Mockito.verify(notesRepository).findTop5ByUserIdOrderByCreatedDateDesc(user)

        val weekStart = monday()
        val weekEnd = weekStart.plusDays(6)
        assertThat(fake.uri.toString())
            .contains("page=0")
            .contains("size=1000")
            .contains("start=$weekStart")
            .contains("end=$weekEnd")
        assertThat(fake.headers).contains(
            "X-User-ID" to user.toString(),
            "X-Time-Zone" to zone.id
        )
    }

    @Test
    fun `get uses requested user id instead of context`() {
        val otherUser = UUID.randomUUID()
        Mockito.`when`(notesRepository.findTop5ByUserIdOrderByCreatedDateDesc(otherUser))
            .thenReturn(emptyList())
        val fake = fakeTasksClient(responseWithTasks(emptyList()))
        ReflectionTestUtils.setField(service, "tasksClient", fake.client)

        service.get(otherUser)

        Mockito.verify(notesRepository).findTop5ByUserIdOrderByCreatedDateDesc(otherUser)
        assertThat(fake.headers).contains("X-User-ID" to otherUser.toString())
    }

    @Test
    fun `get computes weekly progress for daily and regular tasks`() {
        val weekStart = monday()
        val weekEnd = weekStart.plusDays(6)
        val tasks = listOf(
            task(
                type = "DAILY",
                start = weekStart,
                end = weekEnd,
                completions = listOf(
                    weekStart,
                    weekStart,
                    weekStart.plusDays(2),
                    weekStart.minusDays(1),
                    weekEnd.plusDays(1)
                )
            ),
            task(
                type = "DAILY",
                start = weekStart.plusDays(3),
                end = weekStart.plusDays(20),
                completions = listOf(weekStart.plusDays(4))
            ),
            task(
                type = "DAILY",
                start = weekEnd.plusDays(2),
                end = weekEnd.plusDays(5),
                completions = listOf(weekEnd.plusDays(3))
            ),
            task(type = "DAILY", start = null, end = null, completions = null),
            task(type = "UNIQUE", status = "DONE"),
            task(type = "UNIQUE", status = "PENDING"),
            task(
                type = "DAILY",
                start = weekStart.minusDays(10),
                end = weekEnd.plusDays(10),
                completions = listOf(weekStart, weekEnd)
            )
        )
        Mockito.`when`(notesRepository.findTop5ByUserIdOrderByCreatedDateDesc(user)).thenReturn(emptyList())
        val fake = fakeTasksClient(responseWithTasks(tasks))
        ReflectionTestUtils.setField(service, "tasksClient", fake.client)

        val progress = service.get(user).weeklyProgress

        // total: 7 + 4 + 0 + 7 + 1 + 1 + 7 = 27
        // completed: 2 + 1 + 0 + 0 + 1 + 0 + 2 = 6
        assertThat(progress.total).isEqualTo(27)
        assertThat(progress.completed).isEqualTo(6)
    }

    @Test
    fun `get limits returned tasks to ten but computes progress with all of them`() {
        val tasks = (1..12).map { index ->
            TaskResponseDTO(
                id = UUID.randomUUID(),
                title = "T$index",
                type = "UNIQUE",
                status = if (index <= 6) "DONE" else "PENDING"
            )
        }
        Mockito.`when`(notesRepository.findTop5ByUserIdOrderByCreatedDateDesc(user)).thenReturn(emptyList())
        val fake = fakeTasksClient(responseWithTasks(tasks))
        ReflectionTestUtils.setField(service, "tasksClient", fake.client)

        val response = service.get(user)

        assertThat(response.tasks).hasSize(10)
        assertThat(response.tasks.map { it.title })
            .containsExactly("T1", "T2", "T3", "T4", "T5", "T6", "T7", "T8", "T9", "T10")
        assertThat(response.weeklyProgress.total).isEqualTo(12)
        assertThat(response.weeklyProgress.completed).isEqualTo(6)
    }

    @Test
    fun `get falls back to empty tasks when tasks service fails`() {
        Mockito.`when`(notesRepository.findTop5ByUserIdOrderByCreatedDateDesc(user))
            .thenReturn(emptyList())
        val fake = fakeTasksClient(body = null, failOnGet = true)
        ReflectionTestUtils.setField(service, "tasksClient", fake.client)

        val response = service.get(user)

        assertThat(response.tasks).isEmpty()
        assertThat(response.weeklyProgress.total).isZero()
        assertThat(response.weeklyProgress.completed).isZero()
    }

    @Test
    fun `get falls back to empty tasks when tasks response has no data`() {
        Mockito.`when`(notesRepository.findTop5ByUserIdOrderByCreatedDateDesc(user))
            .thenReturn(emptyList())
        val body: DefaultResponse<PageResponse<TaskResponseDTO>> = DefaultResponse("ok", null)
        val fake = fakeTasksClient(body)
        ReflectionTestUtils.setField(service, "tasksClient", fake.client)

        val response = service.get(user)

        assertThat(response.tasks).isEmpty()
        assertThat(response.weeklyProgress.total).isZero()
    }
}
