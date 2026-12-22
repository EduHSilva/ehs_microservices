package com.edu.silva.study.controllers

import com.edu.silva.study.domain.dto.requests.ReviewUrlRequestDTO
import com.edu.silva.study.domain.dto.requests.SimulationGenerateRequestDTO
import com.edu.silva.study.domain.dto.responses.ReviewCheckDTO
import com.edu.silva.study.domain.dto.responses.ReviewReferenceDTO
import com.edu.silva.study.domain.dto.responses.ReviewReportResponseDTO
import com.edu.silva.study.domain.dto.responses.SimulationQuestionDTO
import com.edu.silva.study.domain.dto.responses.SimulationResponseDTO
import com.edu.silva.study.infra.exceptions.GlobalExceptionsHandler
import com.edu.silva.study.infra.exceptions.InvalidRequestException
import com.edu.silva.study.services.ReviewService
import com.edu.silva.study.services.SimulationService
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.http.MediaType
import org.springframework.mock.web.MockMultipartFile
import org.springframework.test.web.servlet.client.RestTestClient
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import java.util.UUID

class ReviewSimulationControllersTest {

    private lateinit var reviewService: ReviewService
    private lateinit var simulationService: SimulationService
    private lateinit var reviewController: ReviewController
    private lateinit var simulationController: SimulationController

    @BeforeEach
    fun setUp() {
        reviewService = Mockito.mock(ReviewService::class.java)
        simulationService = Mockito.mock(SimulationService::class.java)
        reviewController = ReviewController(reviewService)
        simulationController = SimulationController(simulationService)
    }

    private fun report(fileName: String? = "doc.pdf") = ReviewReportResponseDTO(
        documentTitle = "Trabalho Acadêmico",
        fileName = fileName,
        wordCount = 250,
        characterCount = 1500,
        excerpt = "Trecho do documento",
        abntChecks = listOf(
            ReviewCheckDTO("Título identificado", true),
            ReviewCheckDTO("Resumo", false, "Inclua um resumo")
        ),
        references = listOf(
            ReviewReferenceDTO("SILVA, A. (2023).", "Válida", null),
            ReviewReferenceDTO("SOUZA, B.", "Atenção", "Informe o ano")
        ),
        suggestions = listOf("Inclua um resumo", "Informe o ano")
    )

    private fun simulation() = SimulationResponseDTO(
        title = "Simulado de Estudo",
        questions = listOf(
            SimulationQuestionDTO(
                prompt = "Qual é a resposta?",
                options = listOf("A", "B", "C", "D"),
                correctIndex = 1,
                explanation = "Porque sim",
                sourceNoteTitle = "Nota"
            ),
            SimulationQuestionDTO(
                prompt = "Segunda questão?",
                options = listOf("Verdadeiro", "Falso"),
                correctIndex = 0
            )
        )
    )

    private fun webClient(): RestTestClient {
        val builder = MockMvcBuilders.standaloneSetup(reviewController, simulationController)
        builder.setControllerAdvice(GlobalExceptionsHandler())
        return RestTestClient.bindTo(builder.build()).build()
    }

    @Test
    fun `analyze rejects null file without calling service`() {
        assertThatThrownBy { reviewController.analyze(null) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("Envie um arquivo PDF ou Word (.docx).")

        Mockito.verifyNoInteractions(reviewService)
    }

    @Test
    fun `analyze rejects empty file without calling service`() {
        val file = MockMultipartFile("file", "doc.pdf", "application/pdf", ByteArray(0))

        assertThatThrownBy { reviewController.analyze(file) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("Envie um arquivo PDF ou Word (.docx).")

        Mockito.verifyNoInteractions(reviewService)
    }

    @Test
    fun `analyze rejects blank original filename without calling service`() {
        val file = MockMultipartFile(
            "file",
            "   ",
            "application/pdf",
            byteArrayOf(1, 2, 3)
        )

        assertThatThrownBy { reviewController.analyze(file) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("Envie um arquivo PDF ou Word (.docx).")

        Mockito.verifyNoInteractions(reviewService)
    }

    @Test
    fun `analyze rejects null original filename without calling service`() {
        val file = MockMultipartFile(
            "file",
            null as String?,
            "application/pdf",
            byteArrayOf(1, 2, 3)
        )

        assertThatThrownBy { reviewController.analyze(file) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("Envie um arquivo PDF ou Word (.docx).")

        Mockito.verifyNoInteractions(reviewService)
    }

    @Test
    fun `analyze delegates file name and bytes to service`() {
        val bytes = byteArrayOf(37, 80, 68, 70)
        val file = MockMultipartFile("file", "doc.pdf", "application/pdf", bytes)
        val report = report()
        Mockito.`when`(reviewService.analyzeFile("doc.pdf", bytes)).thenReturn(report)

        val response = reviewController.analyze(file)

        assertThat(response.statusCode.value()).isEqualTo(200)
        assertThat(response.body!!.message).isEqualTo("Document analyzed successfully")
        assertThat(response.body!!.data).isSameAs(report)
        Mockito.verify(reviewService).analyzeFile("doc.pdf", bytes)
    }

    @Test
    fun `analyzeUrl delegates url to service`() {
        val request = ReviewUrlRequestDTO("https://example.com/documento.docx")
        val report = report(fileName = null)
        Mockito.`when`(reviewService.analyzeUrl(request.url)).thenReturn(report)

        val response = reviewController.analyzeUrl(request)

        assertThat(response.statusCode.value()).isEqualTo(200)
        assertThat(response.body!!.message).isEqualTo("Document analyzed successfully")
        assertThat(response.body!!.data.documentTitle).isEqualTo("Trabalho Acadêmico")
        assertThat(response.body!!.data.fileName).isNull()
        Mockito.verify(reviewService).analyzeUrl("https://example.com/documento.docx")
    }

    @Test
    fun `generate delegates request to simulation service`() {
        val noteId = UUID.randomUUID()
        val request = SimulationGenerateRequestDTO(
            folderIds = null,
            noteIds = listOf(noteId),
            questionCount = 3,
            difficulty = "easy"
        )
        val simulation = simulation()
        Mockito.`when`(simulationService.generate(request)).thenReturn(simulation)

        val response = simulationController.generate(request)

        assertThat(response.statusCode.value()).isEqualTo(200)
        assertThat(response.body!!.message).isEqualTo("Simulation generated successfully")
        assertThat(response.body!!.data).isSameAs(simulation)
        assertThat(response.body!!.data.title).isEqualTo("Simulado de Estudo")
        assertThat(response.body!!.data.questions).hasSize(2)
        assertThat(response.body!!.data.questions[0].correctIndex).isEqualTo(1)
        Mockito.verify(simulationService).generate(request)
    }

    @Test
    fun `http analyze-url returns report envelope`() {
        val url = "https://example.com"
        val request = ReviewUrlRequestDTO(url)
        val report = report(fileName = null)
        Mockito.`when`(reviewService.analyzeUrl(url)).thenReturn(report)

        webClient().post().uri("/review/analyze-url")
            .contentType(MediaType.APPLICATION_JSON)
            .body("""{"url":"$url"}""")
            .exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Document analyzed successfully")
            .jsonPath("$.data.documentTitle").isEqualTo("Trabalho Acadêmico")
            .jsonPath("$.data.wordCount").isEqualTo(250)
            .jsonPath("$.data.abntChecks.length()").isEqualTo(2)
            .jsonPath("$.data.abntChecks[0].label").isEqualTo("Título identificado")
            .jsonPath("$.data.abntChecks[0].passed").isEqualTo(true)
            .jsonPath("$.data.abntChecks[1].hint").isEqualTo("Inclua um resumo")
            .jsonPath("$.data.references.length()").isEqualTo(2)
            .jsonPath("$.data.suggestions.length()").isEqualTo(2)

        Mockito.verify(reviewService).analyzeUrl(url)
    }

    @Test
    fun `http analyze-url maps invalid request exception to bad request`() {
        val url = "https://internal.local"
        Mockito.`when`(reviewService.analyzeUrl(url))
            .thenThrow(InvalidRequestException("O link aponta para um endereço interno e não pode ser analisado."))

        webClient().post().uri("/review/analyze-url")
            .contentType(MediaType.APPLICATION_JSON)
            .body("""{"url":"$url"}""")
            .exchange()
            .expectStatus().isBadRequest
            .expectBody()
            .jsonPath("$.message")
            .isEqualTo("O link aponta para um endereço interno e não pode ser analisado.")
    }

    @Test
    fun `http analyze multipart returns report envelope`() {
        val bytes = byteArrayOf(37, 80, 68, 70)
        val file = MockMultipartFile("file", "doc.pdf", "application/pdf", bytes)
        val report = report()
        Mockito.`when`(reviewService.analyzeFile("doc.pdf", bytes)).thenReturn(report)
        val mockMvc = MockMvcBuilders.standaloneSetup(reviewController)
            .setControllerAdvice(GlobalExceptionsHandler())
            .build()

        mockMvc.perform(multipart("/review/analyze").file(file))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.message").value("Document analyzed successfully"))
            .andExpect(jsonPath("$.data.documentTitle").value("Trabalho Acadêmico"))

        Mockito.verify(reviewService).analyzeFile("doc.pdf", bytes)
    }

    @Test
    fun `http analyze without file maps invalid request to bad request`() {
        val mockMvc = MockMvcBuilders.standaloneSetup(reviewController)
            .setControllerAdvice(GlobalExceptionsHandler())
            .build()

        mockMvc.perform(multipart("/review/analyze"))
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.message").value("Envie um arquivo PDF ou Word (.docx)."))

        Mockito.verifyNoInteractions(reviewService)
    }

    @Test
    fun `http generate returns simulation envelope`() {
        val noteId = UUID.randomUUID()
        val request = SimulationGenerateRequestDTO(
            folderIds = null,
            noteIds = listOf(noteId),
            questionCount = 3,
            difficulty = "easy"
        )
        val simulation = simulation()
        Mockito.`when`(simulationService.generate(request)).thenReturn(simulation)

        webClient().post().uri("/simulations/generate")
            .contentType(MediaType.APPLICATION_JSON)
            .body("""{"noteIds":["$noteId"],"questionCount":3,"difficulty":"easy"}""")
            .exchange()
            .expectStatus().isOk
            .expectBody()
            .jsonPath("$.message").isEqualTo("Simulation generated successfully")
            .jsonPath("$.data.title").isEqualTo("Simulado de Estudo")
            .jsonPath("$.data.questions.length()").isEqualTo(2)
            .jsonPath("$.data.questions[0].prompt").isEqualTo("Qual é a resposta?")
            .jsonPath("$.data.questions[0].options.length()").isEqualTo(4)
            .jsonPath("$.data.questions[0].options[1]").isEqualTo("B")
            .jsonPath("$.data.questions[0].correctIndex").isEqualTo(1)
            .jsonPath("$.data.questions[1].correctIndex").isEqualTo(0)

        Mockito.verify(simulationService).generate(request)
    }

    @Test
    fun `http generate maps invalid request to bad request`() {
        val request = SimulationGenerateRequestDTO(
            folderIds = null,
            noteIds = null,
            questionCount = 5,
            difficulty = "medium"
        )
        Mockito.`when`(simulationService.generate(request))
            .thenThrow(InvalidRequestException("Selecione ao menos uma pasta ou nota."))

        webClient().post().uri("/simulations/generate")
            .contentType(MediaType.APPLICATION_JSON)
            .body("""{"questionCount":5,"difficulty":"medium"}""")
            .exchange()
            .expectStatus().isBadRequest
            .expectBody()
            .jsonPath("$.message").isEqualTo("Selecione ao menos uma pasta ou nota.")
    }
}
