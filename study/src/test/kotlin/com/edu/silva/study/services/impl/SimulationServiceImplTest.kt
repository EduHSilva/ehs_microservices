package com.edu.silva.study.services.impl

import com.edu.silva.study.domain.dto.requests.SimulationGenerateRequestDTO
import com.edu.silva.study.domain.entities.Notes
import com.edu.silva.study.infra.ai.GroqQuizClient
import com.edu.silva.study.infra.config.RequestTimeZone
import com.edu.silva.study.infra.config.UserContext
import com.edu.silva.study.infra.exceptions.InvalidRequestException
import com.edu.silva.study.repositories.NotesRepository
import com.fasterxml.jackson.databind.ObjectMapper
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import java.util.UUID

class SimulationServiceImplTest {

    private lateinit var notesRepository: NotesRepository
    private lateinit var groq: GroqQuizClient
    private lateinit var service: SimulationServiceImpl
    private lateinit var user: UUID
    private var capturedPrompt: String? = null

    @BeforeEach
    fun setUp() {
        notesRepository = Mockito.mock(NotesRepository::class.java)
        groq = Mockito.mock(GroqQuizClient::class.java)
        service = SimulationServiceImpl(notesRepository, groq, ObjectMapper())
        user = UUID.randomUUID()
        UserContext.setUser(user)
    }

    @AfterEach
    fun tearDown() {
        UserContext.clear()
        RequestTimeZone.clear()
    }

    private fun note(
        title: String = "Nota de estudo",
        content: String = "Conteúdo de biologia celular",
        id: UUID? = UUID.randomUUID()
    ): Notes = Notes(id = id, title = title, content = content, userId = user)

    private fun quizJson(count: Int = 1, title: String = "Simulado"): String {
        val questions = (1..count).joinToString(",") { index ->
            """{"prompt":"Pergunta $index?","options":["A","B","C","D"],"correctIndex":0,"explanation":"Explicação","sourceNoteTitle":"Nota"}"""
        }
        return """{"title":"$title","questions":[$questions]}"""
    }

    private fun stubGroq(answer: (String) -> String) {
        Mockito.`when`(groq.generate(Mockito.anyString())).thenAnswer { invocation ->
            val prompt = invocation.arguments[0] as String
            capturedPrompt = prompt
            answer(prompt)
        }
    }

    @Test
    fun `generate resolves notes by ids and parses quiz`() {
        val noteId = UUID.randomUUID()
        val note = note(id = noteId)
        Mockito.`when`(notesRepository.findAllByUserIdAndIdIn(user, setOf(noteId)))
            .thenReturn(listOf(note))
        stubGroq { quizJson(1, "Prova") }

        val response = service.generate(SimulationGenerateRequestDTO(noteIds = listOf(noteId)))

        assertThat(response.title).isEqualTo("Prova")
        assertThat(response.questions).hasSize(1)
        val question = response.questions.first()
        assertThat(question.prompt).isEqualTo("Pergunta 1?")
        assertThat(question.options).containsExactly("A", "B", "C", "D")
        assertThat(question.correctIndex).isZero()
        assertThat(question.explanation).isEqualTo("Explicação")
        assertThat(question.sourceNoteTitle).isEqualTo("Nota")
        assertThat(capturedPrompt).contains("Nota de estudo").contains("Conteúdo de biologia celular")
    }

    @Test
    fun `generate resolves notes by folders`() {
        val folderId = UUID.randomUUID()
        val note = note(title = "Nota da pasta")
        Mockito.`when`(notesRepository.findAllByUserIdAndFolderIdIn(user, setOf(folderId)))
            .thenReturn(listOf(note))
        stubGroq { quizJson() }

        val response = service.generate(SimulationGenerateRequestDTO(folderIds = listOf(folderId)))

        assertThat(response.questions).hasSize(1)
        assertThat(capturedPrompt).contains("Nota da pasta")
        Mockito.verify(notesRepository).findAllByUserIdAndFolderIdIn(user, setOf(folderId))
        Mockito.verifyNoMoreInteractions(notesRepository)
    }

    @Test
    fun `generate merges note and folder results without duplicating notes`() {
        val noteId = UUID.randomUUID()
        val folderId = UUID.randomUUID()
        val shared = note(title = "Compartilhada", id = noteId)
        val other = note(title = "Outra nota")
        Mockito.`when`(notesRepository.findAllByUserIdAndIdIn(user, setOf(noteId)))
            .thenReturn(listOf(shared))
        Mockito.`when`(notesRepository.findAllByUserIdAndFolderIdIn(user, setOf(folderId)))
            .thenReturn(listOf(shared, other))
        stubGroq { quizJson() }

        service.generate(
            SimulationGenerateRequestDTO(noteIds = listOf(noteId), folderIds = listOf(folderId))
        )

        val prompt = capturedPrompt!!
        assertThat(prompt.split("### Nota: Compartilhada").size - 1).isEqualTo(1)
        assertThat(prompt).contains("### Nota: Outra nota")
    }

    @Test
    fun `generate rejects when no notes are selected or found`() {
        assertThatThrownBy { service.generate(SimulationGenerateRequestDTO()) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("Select at least one note or folder with notes")

        val noteId = UUID.randomUUID()
        Mockito.`when`(notesRepository.findAllByUserIdAndIdIn(user, setOf(noteId)))
            .thenReturn(emptyList())
        assertThatThrownBy { service.generate(SimulationGenerateRequestDTO(noteIds = listOf(noteId))) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessageContaining("Select at least one")

        Mockito.verify(groq, Mockito.never()).generate(Mockito.anyString())
    }

    @Test
    fun `generate ignores notes with null id when merging`() {
        val noteId = UUID.randomUUID()
        Mockito.`when`(notesRepository.findAllByUserIdAndIdIn(user, setOf(noteId)))
            .thenReturn(listOf(note(id = null)))

        assertThatThrownBy { service.generate(SimulationGenerateRequestDTO(noteIds = listOf(noteId))) }
            .isInstanceOf(InvalidRequestException::class.java)
        Mockito.verify(groq, Mockito.never()).generate(Mockito.anyString())
    }

    @Test
    fun `generate rejects when selected notes have no content`() {
        val noteId = UUID.randomUUID()
        Mockito.`when`(notesRepository.findAllByUserIdAndIdIn(user, setOf(noteId)))
            .thenReturn(listOf(note(content = "   ")))

        assertThatThrownBy { service.generate(SimulationGenerateRequestDTO(noteIds = listOf(noteId))) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("The selected notes have no content")
        Mockito.verify(groq, Mockito.never()).generate(Mockito.anyString())
    }

    @Test
    fun `generate skips blank content notes and uses fallback title for blank note title`() {
        val noteId = UUID.randomUUID()
        val folderId = UUID.randomUUID()
        val blank = note(title = "Nota vazia", content = "   ")
        val valid = note(title = "   ", content = "Conteúdo válido")
        Mockito.`when`(notesRepository.findAllByUserIdAndIdIn(user, setOf(noteId))).thenReturn(listOf(blank))
        Mockito.`when`(notesRepository.findAllByUserIdAndFolderIdIn(user, setOf(folderId))).thenReturn(listOf(valid))
        stubGroq { quizJson() }

        service.generate(
            SimulationGenerateRequestDTO(noteIds = listOf(noteId), folderIds = listOf(folderId))
        )

        assertThat(capturedPrompt).contains("### Nota: Sem título")
        assertThat(capturedPrompt).doesNotContain("Nota vazia")
    }

    @Test
    fun `generate clamps question count between 1 and 20 and defaults to 5`() {
        val noteId = UUID.randomUUID()
        Mockito.`when`(notesRepository.findAllByUserIdAndIdIn(user, setOf(noteId)))
            .thenReturn(listOf(note()))
        stubGroq { quizJson() }

        service.generate(SimulationGenerateRequestDTO(noteIds = listOf(noteId), questionCount = 0))
        assertThat(capturedPrompt).contains("exatamente 1 perguntas")

        service.generate(SimulationGenerateRequestDTO(noteIds = listOf(noteId), questionCount = 100))
        assertThat(capturedPrompt).contains("exatamente 20 perguntas")

        service.generate(SimulationGenerateRequestDTO(noteIds = listOf(noteId), questionCount = null))
        assertThat(capturedPrompt).contains("exatamente 5 perguntas")
    }

    @Test
    fun `generate normalizes difficulty aliases`() {
        val noteId = UUID.randomUUID()
        Mockito.`when`(notesRepository.findAllByUserIdAndIdIn(user, setOf(noteId)))
            .thenReturn(listOf(note()))
        stubGroq { quizJson() }

        val cases = listOf(
            "easy" to "easy",
            "FÁCIL" to "easy",
            "facil" to "easy",
            "hard" to "hard",
            "difícil" to "hard",
            "dificil" to "hard",
            "medium" to "medium",
            "qualquer" to "medium",
            null to "medium"
        )
        for ((input, expected) in cases) {
            service.generate(SimulationGenerateRequestDTO(noteIds = listOf(noteId), difficulty = input))
            assertThat(capturedPrompt).contains("Dificuldade: $expected.")
        }
    }

    @Test
    fun `generate extracts json from markdown fence and surrounding text`() {
        val noteId = UUID.randomUUID()
        Mockito.`when`(notesRepository.findAllByUserIdAndIdIn(user, setOf(noteId)))
            .thenReturn(listOf(note()))
        val json = quizJson(1, "Fenced")
        Mockito.`when`(groq.generate(Mockito.anyString())).thenReturn("```json\n$json\n```")

        val fenced = service.generate(SimulationGenerateRequestDTO(noteIds = listOf(noteId)))
        assertThat(fenced.title).isEqualTo("Fenced")

        Mockito.`when`(groq.generate(Mockito.anyString())).thenReturn("Aqui está:\n$json\nFim.")
        val embedded = service.generate(SimulationGenerateRequestDTO(noteIds = listOf(noteId)))
        assertThat(embedded.title).isEqualTo("Fenced")
    }

    @Test
    fun `generate rejects invalid json and missing or empty questions`() {
        val noteId = UUID.randomUUID()
        Mockito.`when`(notesRepository.findAllByUserIdAndIdIn(user, setOf(noteId)))
            .thenReturn(listOf(note()))
        val request = SimulationGenerateRequestDTO(noteIds = listOf(noteId))

        Mockito.`when`(groq.generate(Mockito.anyString())).thenReturn("não é json")
        assertThatThrownBy { service.generate(request) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("AI returned an invalid quiz format")

        Mockito.`when`(groq.generate(Mockito.anyString())).thenReturn("""{"title":"x"}""")
        assertThatThrownBy { service.generate(request) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("AI returned an invalid quiz format")

        Mockito.`when`(groq.generate(Mockito.anyString())).thenReturn("""{"title":"x","questions":[]}""")
        assertThatThrownBy { service.generate(request) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("AI returned an invalid quiz format")
    }

    @Test
    fun `generate skips invalid questions and fails when none remain`() {
        val noteId = UUID.randomUUID()
        Mockito.`when`(notesRepository.findAllByUserIdAndIdIn(user, setOf(noteId)))
            .thenReturn(listOf(note()))
        val request = SimulationGenerateRequestDTO(noteIds = listOf(noteId))
        val invalidQuestions = """
            {"title":"Simulado","questions":[
              {"options":["A","B"],"correctIndex":0},
              {"prompt":"  ","options":["A","B"],"correctIndex":0},
              {"prompt":"Sem array","options":"A","correctIndex":0},
              {"prompt":"Poucas opções","options":["A",""],"correctIndex":0},
              {"prompt":"Índice inválido","options":["A","B"],"correctIndex":5},
              {"prompt":"Índice ausente","options":["A","B"]}
            ]}
        """.trimIndent()
        Mockito.`when`(groq.generate(Mockito.anyString())).thenReturn(invalidQuestions)
        assertThatThrownBy { service.generate(request) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("AI returned an invalid quiz format")

        val mixed = """
            {"title":"Simulado","questions":[
              {"prompt":"Inválida","options":["A"],"correctIndex":0},
              {"prompt":"Válida","options":["","Certa","","Errada"],"correctIndex":3,"explanation":"  Porque  ","sourceNoteTitle":"  Nota X  "}
            ]}
        """.trimIndent()
        Mockito.`when`(groq.generate(Mockito.anyString())).thenReturn(mixed)
        val response = service.generate(request)
        assertThat(response.questions).hasSize(1)
        val question = response.questions.first()
        assertThat(question.prompt).isEqualTo("Válida")
        assertThat(question.options).containsExactly("Certa", "Errada")
        assertThat(question.correctIndex).isEqualTo(1)
        assertThat(question.explanation).isEqualTo("Porque")
        assertThat(question.sourceNoteTitle).isEqualTo("Nota X")
    }

    @Test
    fun `generate uses fallback title and trims optional fields`() {
        val noteId = UUID.randomUUID()
        Mockito.`when`(notesRepository.findAllByUserIdAndIdIn(user, setOf(noteId)))
            .thenReturn(listOf(note()))
        Mockito.`when`(groq.generate(Mockito.anyString())).thenReturn(
            """{"title":"  ","questions":[{"prompt":"P?","options":["A","B"],"correctIndex":0,"explanation":"  ","sourceNoteTitle":"  "}]}"""
        )

        val response = service.generate(SimulationGenerateRequestDTO(noteIds = listOf(noteId)))

        assertThat(response.title).isEqualTo("Simulado")
        assertThat(response.questions.first().explanation).isNull()
        assertThat(response.questions.first().sourceNoteTitle).isNull()
    }

    @Test
    fun `generate limits number of returned questions to requested count`() {
        val noteId = UUID.randomUUID()
        Mockito.`when`(notesRepository.findAllByUserIdAndIdIn(user, setOf(noteId)))
            .thenReturn(listOf(note()))
        Mockito.`when`(groq.generate(Mockito.anyString())).thenReturn(quizJson(4))

        val response = service.generate(
            SimulationGenerateRequestDTO(noteIds = listOf(noteId), questionCount = 2)
        )

        assertThat(response.questions).hasSize(2)
    }

    @Test
    fun `generate truncates very long context`() {
        val noteId = UUID.randomUUID()
        Mockito.`when`(notesRepository.findAllByUserIdAndIdIn(user, setOf(noteId)))
            .thenReturn(listOf(note(content = "x".repeat(13_000))))
        stubGroq { quizJson() }

        service.generate(SimulationGenerateRequestDTO(noteIds = listOf(noteId)))

        assertThat(capturedPrompt).contains("[...]")
        assertThat(capturedPrompt!!.length).isLessThan(13_500)
    }
}
