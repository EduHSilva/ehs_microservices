package com.edu.silva.study.services.impl

import com.edu.silva.study.domain.dto.requests.FocusRequestDTO
import com.edu.silva.study.domain.entities.Focus
import com.edu.silva.study.infra.config.RequestTimeZone
import com.edu.silva.study.infra.config.UserContext
import com.edu.silva.study.infra.exceptions.EntityNotFoundException
import com.edu.silva.study.repositories.FocusRepository
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.Mockito
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Optional
import java.util.UUID

class FocusServiceImplTest {

    private lateinit var repository: FocusRepository
    private lateinit var service: FocusServiceImpl
    private lateinit var user: UUID

    @BeforeEach
    fun setUp() {
        repository = Mockito.mock(FocusRepository::class.java)
        service = FocusServiceImpl(repository)
        user = UUID.randomUUID()
        UserContext.setUser(user)
        RequestTimeZone.set(ZoneId.of("America/Sao_Paulo").id)
    }

    @AfterEach
    fun tearDown() {
        UserContext.clear()
        RequestTimeZone.clear()
    }

    private fun session(minutes: Int = 25, title: String = "Estudo"): Focus = Focus(
        id = UUID.randomUUID(),
        minutes = minutes,
        title = title,
        completedAt = Date(1_700_000_000_000),
        userId = user
    )

    @Test
    fun `findAll without date queries all sessions of user`() {
        val pageable = PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "completedAt"))
        val sessions = listOf(session(25, "A"), session(50, "B"))
        Mockito.`when`(repository.findAllByUserId(user, pageable))
            .thenReturn(PageImpl(sessions, pageable, 2))

        val page = service.findAll(null, 0, 10)

        assertThat(page.content).hasSize(2)
        assertThat(page.content.map { it.title }).containsExactly("A", "B")
        assertThat(page.content.first().minutes).isEqualTo(25)
        Mockito.verify(repository).findAllByUserId(user, pageable)
        Mockito.verifyNoMoreInteractions(repository)
    }

    @Test
    fun `findAll with date converts day boundaries in request timezone`() {
        val zone = ZoneId.of("America/Sao_Paulo")
        val day = LocalDate.of(2026, 3, 10)
        val dateAtNoon = Date.from(day.atStartOfDay(zone).plusHours(12).toInstant())
        val start = Date.from(day.atStartOfDay(zone).toInstant())
        val end = Date.from(day.plusDays(1).atStartOfDay(zone).minusNanos(1).toInstant())
        val pageable = PageRequest.of(1, 5, Sort.by(Sort.Direction.DESC, "completedAt"))
        val sessions = listOf(session(30, "Foco"))
        Mockito.`when`(repository.findByUserIdAndCompletedAtBetween(user, start, end, pageable))
            .thenReturn(PageImpl(sessions, pageable, 1))

        val page = service.findAll(dateAtNoon, 1, 5)

        assertThat(page.content).hasSize(1)
        assertThat(page.content.first().title).isEqualTo("Foco")
        Mockito.verify(repository).findByUserIdAndCompletedAtBetween(user, start, end, pageable)
    }

    @Test
    fun `findAll with date uses day in current request timezone`() {
        RequestTimeZone.set("UTC")
        val instant = java.time.Instant.parse("2026-03-10T02:00:00Z")
        val day = LocalDate.of(2026, 3, 10)
        val start = Date.from(day.atStartOfDay(ZoneId.of("UTC")).toInstant())
        val end = Date.from(day.plusDays(1).atStartOfDay(ZoneId.of("UTC")).minusNanos(1).toInstant())
        val pageable = PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "completedAt"))
        Mockito.`when`(repository.findByUserIdAndCompletedAtBetween(user, start, end, pageable))
            .thenReturn(newEmptyPage(pageable))

        service.findAll(Date.from(instant), 0, 10)

        Mockito.verify(repository).findByUserIdAndCompletedAtBetween(user, start, end, pageable)
    }

    private fun newEmptyPage(pageable: PageRequest) = PageImpl<Focus>(emptyList(), pageable, 0)

    @Test
    fun `findById maps session and rejects null or missing`() {
        val session = session(45, "Leitura")
        Mockito.`when`(repository.findByIdAndUserId(session.id!!, user)).thenReturn(Optional.of(session))

        val response = service.findById(session.id)

        assertThat(response.id).isEqualTo(session.id)
        assertThat(response.minutes).isEqualTo(45)
        assertThat(response.title).isEqualTo("Leitura")
        assertThat(response.completedAt).isEqualTo(session.completedAt)

        assertThatThrownBy { service.findById(null) }
            .isInstanceOf(EntityNotFoundException::class.java)
        val missing = UUID.randomUUID()
        Mockito.`when`(repository.findByIdAndUserId(missing, user)).thenReturn(Optional.empty())
        assertThatThrownBy { service.findById(missing) }
            .isInstanceOf(EntityNotFoundException::class.java)
    }

    @Test
    fun `add sets completed date and current user`() {
        val before = Date()
        Mockito.`when`(repository.save(Mockito.any(Focus::class.java))).thenAnswer { invocation ->
            val entity = invocation.arguments[0] as Focus
            entity.id = UUID.randomUUID()
            entity
        }

        val response = service.add(FocusRequestDTO(minutes = 25, title = "Pomodoro"))

        assertThat(response.id).isNotNull()
        assertThat(response.minutes).isEqualTo(25)
        assertThat(response.title).isEqualTo("Pomodoro")
        assertThat(response.completedAt).isNotNull()
        assertThat(response.completedAt!!.time).isGreaterThanOrEqualTo(before.time)
        val captor = ArgumentCaptor.forClass(Focus::class.java)
        Mockito.verify(repository).save(captor.capture())
        assertThat(captor.value.userId).isEqualTo(user)
    }

    @Test
    fun `update changes minutes and title`() {
        val session = session(25, "Antigo")
        Mockito.`when`(repository.findByIdAndUserId(session.id!!, user)).thenReturn(Optional.of(session))
        Mockito.`when`(repository.save(session)).thenReturn(session)

        val response = service.update(session.id, FocusRequestDTO(minutes = 50, title = "Novo"))

        assertThat(session.minutes).isEqualTo(50)
        assertThat(session.title).isEqualTo("Novo")
        assertThat(response.minutes).isEqualTo(50)
        assertThat(response.title).isEqualTo("Novo")
    }

    @Test
    fun `update rejects null id and missing session`() {
        assertThatThrownBy { service.update(null, FocusRequestDTO(10, "x")) }
            .isInstanceOf(EntityNotFoundException::class.java)

        val id = UUID.randomUUID()
        Mockito.`when`(repository.findByIdAndUserId(id, user)).thenReturn(Optional.empty())
        assertThatThrownBy { service.update(id, FocusRequestDTO(10, "x")) }
            .isInstanceOf(EntityNotFoundException::class.java)
        Mockito.verify(repository, Mockito.never()).save(Mockito.any(Focus::class.java))
    }
}
