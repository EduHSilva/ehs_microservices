package com.edu.silva.study.infra.review

import com.edu.silva.study.infra.exceptions.InvalidRequestException
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.font.PDType1Font
import org.apache.pdfbox.pdmodel.font.Standard14Fonts
import org.apache.poi.xwpf.usermodel.XWPFDocument
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream

class ReviewAnalyzerTest {

    private val extractor = DocumentTextExtractor()
    private val analyzer = AbntAnalyzer()

    @Test
    fun `extrai texto do docx e identifica estrutura ABNT`() {
        val document = XWPFDocument()
        listOf(
            "Análise de dados educacionais",
            "RESUMO",
            "Este trabalho analisa dados de estudantes.",
            "1 INTRODUÇÃO",
            "O objetivo é avaliar o desempenho (SILVA, 2023).",
            "2 CONCLUSÃO",
            "Considerações finais sobre os resultados.",
            "REFERÊNCIAS",
            "SILVA, João. Análise de dados educacionais. São Paulo: Editora, 2023.",
            "ADAMS, Mary. Estatística aplicada à educação. Rio de Janeiro: Campus, 2021."
        ).forEach { line -> document.createParagraph().createRun().setText(line) }

        val output = ByteArrayOutputStream()
        document.use { it.write(output) }

        val text = extractor.extract("tcc.docx", output.toByteArray())
        assertTrue(text.contains("INTRODUÇÃO"))

        val report = analyzer.analyze(text, "tcc.docx")
        assertEquals("Análise de dados educacionais", report.documentTitle)
        assertTrue(report.wordCount > 10)
        assertTrue(report.abntChecks.first { it.label == "Seção de introdução" }.passed)
        assertTrue(report.abntChecks.first { it.label == "Seção de referências" }.passed)
        assertEquals(2, report.references.size)
    }

    @Test
    fun `extrai texto de pdf`() {
        val pdf = PDDocument()
        val page = PDPage()
        pdf.addPage(page)
        PDPageContentStream(pdf, page).use { stream ->
            stream.beginText()
            stream.setFont(PDType1Font(Standard14Fonts.FontName.HELVETICA), 12f)
            stream.newLineAtOffset(50f, 700f)
            stream.showText("Introducao ao trabalho academico")
            stream.endText()
        }
        val output = ByteArrayOutputStream()
        pdf.use { it.save(output) }

        val text = extractor.extract("tcc.pdf", output.toByteArray())
        assertTrue(text.contains("Introducao ao trabalho academico"))
    }

    @Test
    fun `bloqueia link para endereco interno`() {
        assertThrows(InvalidRequestException::class.java) {
            extractor.extractUrl("http://localhost:8080/documento.pdf")
        }
        assertThrows(InvalidRequestException::class.java) {
            extractor.extractUrl("http://127.0.0.1/documento.pdf")
        }
    }

    @Test
    fun `rejeita formato doc antigo`() {
        assertThrows(InvalidRequestException::class.java) {
            extractor.extract("tcc.doc", byteArrayOf(1, 2, 3))
        }
    }
}
