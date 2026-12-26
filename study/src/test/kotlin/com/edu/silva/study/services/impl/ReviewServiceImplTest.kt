package com.edu.silva.study.services.impl

import com.edu.silva.study.domain.dto.responses.ReviewReportResponseDTO
import com.edu.silva.study.infra.exceptions.InvalidRequestException
import com.edu.silva.study.infra.review.AbntAnalyzer
import com.edu.silva.study.infra.review.DocumentTextExtractor
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito

class ReviewServiceImplTest {

    private lateinit var extractor: DocumentTextExtractor
    private lateinit var analyzer: AbntAnalyzer
    private lateinit var service: ReviewServiceImpl

    @BeforeEach
    fun setUp() {
        extractor = Mockito.mock(DocumentTextExtractor::class.java)
        analyzer = Mockito.mock(AbntAnalyzer::class.java)
        service = ReviewServiceImpl(extractor, analyzer, StubStudyCreditsService())
    }

    private fun report(fileName: String? = "doc.pdf") = ReviewReportResponseDTO(
        documentTitle = "Título",
        fileName = fileName,
        wordCount = 10,
        characterCount = 50,
        excerpt = "trecho",
        abntChecks = emptyList(),
        references = emptyList(),
        suggestions = emptyList()
    )

    @Test
    fun `analyzeFile rejects empty bytes without calling dependencies`() {
        assertThatThrownBy { service.analyzeFile("doc.pdf", ByteArray(0)) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("Envie um arquivo PDF ou Word (.docx).")
        Mockito.verifyNoInteractions(extractor, analyzer)
    }

    @Test
    fun `analyzeFile extracts text and delegates to analyzer`() {
        val bytes = "conteúdo".toByteArray()
        val expected = report("doc.pdf")
        Mockito.`when`(extractor.extract("doc.pdf", bytes)).thenReturn("texto extraído")
        Mockito.`when`(analyzer.analyze("texto extraído", "doc.pdf")).thenReturn(expected)

        val result = service.analyzeFile("doc.pdf", bytes)

        assertThat(result).isSameAs(expected)
        Mockito.verify(extractor).extract("doc.pdf", bytes)
        Mockito.verify(analyzer).analyze("texto extraído", "doc.pdf")
    }

    @Test
    fun `analyzeFile accepts null file name`() {
        val bytes = "conteúdo".toByteArray()
        val expected = report(null)
        Mockito.`when`(extractor.extract(null, bytes)).thenReturn("texto")
        Mockito.`when`(analyzer.analyze("texto", null)).thenReturn(expected)

        val result = service.analyzeFile(null, bytes)

        assertThat(result).isSameAs(expected)
        Mockito.verify(extractor).extract(null, bytes)
        Mockito.verify(analyzer).analyze("texto", null)
    }

    @Test
    fun `analyzeFile rejects blank extracted text`() {
        val bytes = "vazio".toByteArray()
        Mockito.`when`(extractor.extract("doc.pdf", bytes)).thenReturn("  \n\t  ")

        assertThatThrownBy { service.analyzeFile("doc.pdf", bytes) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage(
                "Não foi possível extrair texto do documento. Se for um PDF digitalizado, envie a versão com texto."
            )
        Mockito.verifyNoInteractions(analyzer)
    }

    @Test
    fun `analyzeFile propagates extraction failure`() {
        val bytes = "ruim".toByteArray()
        Mockito.`when`(extractor.extract("doc.doc", bytes))
            .thenThrow(InvalidRequestException("formato antigo"))

        assertThatThrownBy { service.analyzeFile("doc.doc", bytes) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("formato antigo")
        Mockito.verifyNoInteractions(analyzer)
    }

    @Test
    fun `analyzeFile propagates analyzer failure`() {
        val bytes = "bom".toByteArray()
        Mockito.`when`(extractor.extract("doc.pdf", bytes)).thenReturn("texto")
        Mockito.`when`(analyzer.analyze("texto", "doc.pdf"))
            .thenThrow(IllegalStateException("analyzer falhou"))

        assertThatThrownBy { service.analyzeFile("doc.pdf", bytes) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessage("analyzer falhou")
    }

    @Test
    fun `analyzeUrl extracts from url and delegates to analyzer`() {
        val url = "https://example.com/trabalho.pdf"
        val expected = report(url)
        Mockito.`when`(extractor.extractUrl(url)).thenReturn("texto da url")
        Mockito.`when`(analyzer.analyze("texto da url", url)).thenReturn(expected)

        val result = service.analyzeUrl(url)

        assertThat(result).isSameAs(expected)
        Mockito.verify(extractor).extractUrl(url)
        Mockito.verify(analyzer).analyze("texto da url", url)
    }

    @Test
    fun `analyzeUrl rejects blank extracted text`() {
        val url = "https://example.com/vazio.pdf"
        Mockito.`when`(extractor.extractUrl(url)).thenReturn("   ")

        assertThatThrownBy { service.analyzeUrl(url) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage(
                "Não foi possível extrair texto do documento. Se for um PDF digitalizado, envie a versão com texto."
            )
        Mockito.verifyNoInteractions(analyzer)
    }

    @Test
    fun `analyzeUrl propagates extractor failure`() {
        val url = "http://localhost/arquivo.pdf"
        Mockito.`when`(extractor.extractUrl(url))
            .thenThrow(InvalidRequestException("O link aponta para um endereço interno e não pode ser analisado."))

        assertThatThrownBy { service.analyzeUrl(url) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("O link aponta para um endereço interno e não pode ser analisado.")
        Mockito.verifyNoInteractions(analyzer)
    }
}
