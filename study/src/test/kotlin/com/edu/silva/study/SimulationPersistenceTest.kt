package com.edu.silva.study

import com.edu.silva.study.domain.dto.requests.SimulationAttemptRequestDTO
import com.edu.silva.study.domain.dto.requests.SimulationGenerateRequestDTO
import com.edu.silva.study.domain.entities.Notes
import com.edu.silva.study.infra.ai.GroqQuizClient
import com.edu.silva.study.infra.config.RequestTimeZone
import com.edu.silva.study.infra.config.UserContext
import com.edu.silva.study.infra.exceptions.EntityNotFoundException
import com.edu.silva.study.repositories.NotesRepository
import com.edu.silva.study.repositories.SimulationAttemptRepository
import com.edu.silva.study.repositories.SimulationRepository
import com.edu.silva.study.services.SimulationService
import com.edu.silva.study.services.StudyCreditsService
import com.edu.silva.study.services.impl.SimulationServiceImpl
import com.edu.silva.study.services.impl.StubStudyCreditsService
import com.fasterxml.jackson.databind.ObjectMapper
import jakarta.persistence.EntityManager
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.test.context.ActiveProfiles
import java.util.UUID

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import(SimulationServiceImpl::class, SimulationPersistenceTest.TestConfig::class)
class SimulationPersistenceTest {

    @TestConfiguration
    class TestConfig {
        @Bean
        fun objectMapper(): ObjectMapper = ObjectMapper()

        @Bean
        fun groqQuizClient(): GroqQuizClient = Mockito.mock(GroqQuizClient::class.java)

        @Bean
        fun studyCreditsService(): StudyCreditsService = StubStudyCreditsService()
    }

    @Autowired
    private lateinit var simulationService: SimulationService

    @Autowired
    private lateinit var groq: GroqQuizClient

    @Autowired
    private lateinit var notesRepository: NotesRepository

    @Autowired
    private lateinit var simulationRepository: SimulationRepository

    @Autowired
    private lateinit var attemptRepository: SimulationAttemptRepository

    @Autowired
    private lateinit var entityManager: EntityManager

    private lateinit var user: UUID

    private val quizJson = """
        {"title":"Simulado persistido","questions":[
          {"prompt":"Q1","options":["A","B","C","D"],"correctIndex":1,"explanation":"E1","sourceNoteTitle":"Nota"},
          {"prompt":"Q2","options":["V","F"],"correctIndex":0}
        ]}
    """.trimIndent()

    @BeforeEach
    fun setUp() {
        user = UUID.randomUUID()
        UserContext.setUser(user)
        RequestTimeZone.set("UTC")
        Mockito.`when`(groq.generate(Mockito.anyString())).thenReturn(quizJson)
    }

    @AfterEach
    fun tearDown() {
        UserContext.clear()
        RequestTimeZone.clear()
    }

    private fun saveNote(content: String = "Conteúdo de estudo"): Notes =
        notesRepository.saveAndFlush(Notes(title = "Nota", content = content, userId = user))

    @Test
    fun `generated simulation is stored and returned in history detail with attempts`() {
        val note = saveNote()

        val generated = simulationService.generate(
            SimulationGenerateRequestDTO(noteIds = listOf(note.id!!), questionCount = 2, difficulty = "facil")
        )
        entityManager.flush()
        entityManager.clear()

        assertThat(generated.id).isNotNull
        assertThat(generated.difficulty).isEqualTo("easy")
        assertThat(generated.createdAt).isNotNull
        assertThat(simulationRepository.findById(generated.id!!)).isPresent()

        val attempt = simulationService.submitAttempt(
            generated.id,
            SimulationAttemptRequestDTO(answers = listOf(1, 1))
        )
        entityManager.flush()
        entityManager.clear()

        assertThat(attempt.correct).isEqualTo(1)
        assertThat(attempt.total).isEqualTo(2)
        assertThat(attempt.answers).containsExactly(1, 1)

        val detail = simulationService.findById(generated.id)
        assertThat(detail.title).isEqualTo("Simulado persistido")
        assertThat(detail.questions).hasSize(2)
        assertThat(detail.attempts).singleElement().satisfies({
            assertThat(it.correct).isEqualTo(1)
            assertThat(it.answers).containsExactly(1, 1)
            assertThat(it.submittedAt).isNotNull
        })

        val history = simulationService.findAll(0, 10)
        assertThat(history.content).singleElement().satisfies({
            assertThat(it.id).isEqualTo(generated.id)
            assertThat(it.questionCount).isEqualTo(2)
            assertThat(it.attemptsCount).isEqualTo(1)
            assertThat(it.bestCorrect).isEqualTo(1)
            assertThat(it.lastCorrect).isEqualTo(1)
        })
    }

    @Test
    fun `simulations attempts are isolated by user and deleted in cascade`() {
        val note = saveNote()
        val generated = simulationService.generate(
            SimulationGenerateRequestDTO(noteIds = listOf(note.id!!), questionCount = 2)
        )
        simulationService.submitAttempt(generated.id, SimulationAttemptRequestDTO(answers = listOf(0, 0)))
        entityManager.flush()
        entityManager.clear()

        val otherUser = UUID.randomUUID()
        UserContext.setUser(otherUser)
        assertThatThrownBy { simulationService.findById(generated.id) }
            .isInstanceOf(EntityNotFoundException::class.java)
        assertThatThrownBy { simulationService.submitAttempt(generated.id, SimulationAttemptRequestDTO(answers = listOf(0, 0))) }
            .isInstanceOf(EntityNotFoundException::class.java)
        assertThatThrownBy { simulationService.delete(generated.id) }
            .isInstanceOf(EntityNotFoundException::class.java)
        assertThat(simulationService.findAll(0, 10).content).isEmpty()

        UserContext.setUser(user)
        simulationService.delete(generated.id)
        entityManager.flush()
        entityManager.clear()

        assertThat(simulationRepository.findById(generated.id!!)).isEmpty()
        assertThat(attemptRepository.findAll()).isEmpty()
    }
}
