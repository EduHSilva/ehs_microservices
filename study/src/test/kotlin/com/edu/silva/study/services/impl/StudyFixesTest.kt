package com.edu.silva.study.services.impl

import com.edu.silva.study.domain.dto.requests.FlashcardReviewRequestDTO
import com.edu.silva.study.domain.dto.requests.SimulationGenerateRequestDTO
import com.edu.silva.study.domain.entities.Flashcard
import com.edu.silva.study.domain.entities.Notes
import com.edu.silva.study.infra.ai.GroqQuizClient
import com.edu.silva.study.infra.config.RequestTimeZone
import com.edu.silva.study.infra.config.UserContext
import com.edu.silva.study.repositories.FlashcardAudioRepository
import com.edu.silva.study.repositories.FlashcardDeckRepository
import com.edu.silva.study.repositories.FlashcardRepository
import com.edu.silva.study.repositories.FolderRepository
import com.edu.silva.study.repositories.NotesRepository
import com.edu.silva.study.services.FlashcardAudioValidator
import com.fasterxml.jackson.databind.ObjectMapper
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Date
import java.util.Optional
import java.util.UUID

class StudyFixesTest {

    @AfterEach
    fun tearDown() {
        UserContext.clear()
        RequestTimeZone.clear()
    }

    @Test
    fun `simulation remaps correctIndex after dropping blank options`() {
        val userId = UUID.randomUUID()
        UserContext.setUser(userId)
        val noteId = UUID.randomUUID()
        val note = Notes(id = noteId, title = "Nota", content = "Conteúdo", userId = userId)
        val notesRepository = Mockito.mock(NotesRepository::class.java)
        val groq = Mockito.mock(GroqQuizClient::class.java)
        Mockito.`when`(notesRepository.findAllByUserIdAndIdIn(userId, setOf(noteId))).thenReturn(listOf(note))
        val json = """
            {"title":"Simulado","questions":[{
              "prompt":"Qual?",
              "options":["", "Certa", "Errada"],
              "correctIndex":1,
              "explanation":"Porque sim"
            }]}
        """.trimIndent()
        Mockito.`when`(groq.generate(anyString())).thenReturn(json)
        val simulationRepository = Mockito.mock(com.edu.silva.study.repositories.SimulationRepository::class.java)
        val attemptRepository = Mockito.mock(com.edu.silva.study.repositories.SimulationAttemptRepository::class.java)
        Mockito.`when`(simulationRepository.saveAndFlush(Mockito.any(com.edu.silva.study.domain.entities.Simulation::class.java)))
            .thenAnswer { it.arguments[0] }
        val service = SimulationServiceImpl(notesRepository, Mockito.mock(FolderRepository::class.java), simulationRepository, attemptRepository, groq, ObjectMapper(), StubStudyCreditsService())

        val response = service.generate(SimulationGenerateRequestDTO(noteIds = listOf(noteId)))

        val question = response.questions.first()
        assertEquals(listOf("Certa", "Errada"), question.options)
        assertEquals(0, question.correctIndex)
    }

    @Test
    fun `flashcard review schedules next day at start of day in request timezone`() {
        val userId = UUID.randomUUID()
        UserContext.setUser(userId)
        val zone = ZoneId.of("America/Sao_Paulo")
        RequestTimeZone.set(zone.id)
        val deckRepository = Mockito.mock(FlashcardDeckRepository::class.java)
        val cardRepository = Mockito.mock(FlashcardRepository::class.java)
        val cardId = UUID.randomUUID()
        val card = Flashcard(id = cardId, front = "f", back = "b", userId = userId)
        Mockito.`when`(cardRepository.findByIdAndUserId(cardId, userId)).thenReturn(Optional.of(card))
        Mockito.`when`(cardRepository.save(card)).thenAnswer { it.arguments[0] as Flashcard }
        val service = FlashcardServiceImpl(
            deckRepository,
            cardRepository,
            Mockito.mock(FlashcardAudioRepository::class.java),
            FlashcardAudioValidator()
        )

        val reviewed = service.reviewCard(cardId, FlashcardReviewRequestDTO("good"))

        val due = ZonedDateTime.ofInstant(reviewed.dueDate!!.toInstant(), zone)
        val tomorrow = LocalDate.now(zone).plusDays(1)
        assertEquals(tomorrow, due.toLocalDate())
        assertEquals(0, due.hour)
        assertEquals(0, due.minute)
        assertNotNull(reviewed.lastReviewedAt)
    }
}
