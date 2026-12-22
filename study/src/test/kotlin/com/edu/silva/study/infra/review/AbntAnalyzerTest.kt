package com.edu.silva.study.infra.review

import com.edu.silva.study.domain.dto.responses.ReviewCheckDTO
import com.edu.silva.study.domain.dto.responses.ReviewReportResponseDTO
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class AbntAnalyzerTest {

    private val analyzer = AbntAnalyzer()

    private fun check(report: ReviewReportResponseDTO, label: String): ReviewCheckDTO =
        report.abntChecks.single { it.label == label }

    private fun passingDocument(): String {
        val filler = (
            "O texto acadêmico apresenta conteúdo relevante sobre metodologia científica " +
                "e análise documental. "
            ).repeat(15)
        return buildString {
            append("Estudo Sobre Qualidade Acadêmica\n\n")
            append("RESUMO\n")
            append("Este resumo descreve a pesquisa realizada.\n\n")
            append("1 INTRODUÇÃO\n")
            append("O objetivo deste trabalho é analisar a qualidade acadêmica (SOUZA, 2023).\n")
            append(filler).append("\n\n")
            append("2 DESENVOLVIMENTO\n")
            append("O desenvolvimento discute normas técnicas e formatação adequada.\n\n")
            append("3 CONCLUSÃO\n")
            append("Os resultados indicam conformidade com as normas técnicas.\n\n")
            append("REFERÊNCIAS\n")
            append("ASSIS, Machado de. Dom Casmurro. Rio de Janeiro: Editora Nacional, 1999.\n")
            append("SOUZA, João. Pesquisa Acadêmica Aplicada. São Paulo: Editora Central, 2023.")
        }
    }

    @Test
    fun `analyze returns all thirteen checks in order and passes a compliant document`() {
        val report = analyzer.analyze(passingDocument(), "trabalho.pdf")

        assertThat(report.abntChecks.map { it.label }).containsExactly(
            "Título identificado",
            "Seção de introdução",
            "Objetivos declarados",
            "Conclusão / considerações finais",
            "Resumo",
            "Seção de referências",
            "Citações no texto",
            "Referências com ano",
            "Referências em ordem alfabética",
            "Numeração de seções",
            "Parágrafos identificáveis",
            "Uso moderado da primeira pessoa",
            "Texto com volume mínimo"
        )
        assertThat(report.abntChecks).allSatisfy { check ->
            assertThat(check.passed).describedAs(check.label).isTrue()
            assertThat(check.hint).isNull()
        }
        assertThat(report.suggestions).isEmpty()
        assertThat(report.documentTitle).isEqualTo("Estudo Sobre Qualidade Acadêmica")
        assertThat(report.fileName).isEqualTo("trabalho.pdf")
        assertThat(report.wordCount).isGreaterThanOrEqualTo(200)
        assertThat(report.characterCount).isPositive()
        assertThat(report.references).hasSize(2)
        assertThat(report.references.map { it.status }).containsOnly("Válida")
        assertThat(report.references).allSatisfy { reference ->
            assertThat(reference.hint).isNull()
        }
    }

    @Test
    fun `analyze reports suggestions for every failed check on empty document`() {
        val report = analyzer.analyze("   \n\n\t ", null)

        assertThat(report.abntChecks).hasSize(13)
        val failed = report.abntChecks.filter { !it.passed }
        assertThat(failed).hasSize(11)
        assertThat(report.abntChecks.single { it.label == "Referências em ordem alfabética" }.passed).isTrue()
        assertThat(report.abntChecks.single { it.label == "Uso moderado da primeira pessoa" }.passed).isTrue()
        assertThat(report.suggestions).containsExactly(
            "Inclua um título claro no início do documento.",
            "Adicione uma seção INTRODUÇÃO com o tema e os objetivos do trabalho.",
            "Deixe explícito o objetivo do trabalho na introdução.",
            "Inclua CONCLUSÃO ou CONSIDERAÇÕES FINAIS ao final do texto.",
            "Inclua um RESUMO (e, se houver, ABSTRACT) com palavras-chave.",
            "Inclua a seção REFERÊNCIAS ao final do trabalho.",
            "Use citações no padrão ABNT, por exemplo (SILVA, 2023).",
            "Nas referências, informe o ano de publicação de cada obra.",
            "Numere as seções (ex.: 1 INTRODUÇÃO, 2 DESENVOLVIMENTO...).",
            "O documento parece um único bloco; separe o texto em parágrafos para melhor legibilidade.",
            "O texto é muito curto para uma revisão ABNT consistente."
        )
        assertThat(report.suggestions).doesNotHaveDuplicates()
        assertThat(report.documentTitle).isEqualTo("Documento")
        assertThat(report.fileName).isNull()
        assertThat(report.wordCount).isZero()
        assertThat(report.characterCount).isZero()
        assertThat(report.excerpt).isEmpty()
        assertThat(report.references).isEmpty()
    }

    @Test
    fun `analyze falls back to file name when document has no title and file name is present`() {
        val report = analyzer.analyze(" \n \n", "arquivo.pdf")

        assertThat(report.documentTitle).isEqualTo("arquivo.pdf")
        assertThat(report.fileName).isEqualTo("arquivo.pdf")
    }

    @Test
    fun `analyze extracts first non empty line as title and truncates to 140 characters`() {
        val normal = analyzer.analyze("\n\n   Meu Título   \nConteúdo", "f.pdf")
        assertThat(normal.documentTitle).isEqualTo("Meu Título")

        val long = analyzer.analyze("a".repeat(145) + "\nConteúdo", "f.pdf")
        assertThat(long.documentTitle).hasSize(140)
        assertThat(long.documentTitle).isEqualTo("a".repeat(140))
        assertThat(check(long, "Título identificado").passed).isTrue()

        val tooShort = analyzer.analyze("abc\nConteúdo", "f.pdf")
        assertThat(tooShort.documentTitle).isEqualTo("abc")
        val titleCheck = check(tooShort, "Título identificado")
        assertThat(titleCheck.passed).isFalse()
        assertThat(titleCheck.hint).isEqualTo("Inclua um título claro no início do documento.")

        val minimum = analyzer.analyze("abcde", "f.pdf")
        assertThat(check(minimum, "Título identificado").passed).isTrue()
    }

    @Test
    fun `analyze normalizes CRLF and lone CR in character count and paragraph detection`() {
        val report = analyzer.analyze("  Título  \r\nLinha\rOutra  ", "f.pdf")

        assertThat(report.characterCount).isEqualTo("Título  \nLinha\nOutra".length)
        assertThat(check(report, "Parágrafos identificáveis").passed).isFalse()

        val crlfBlank = analyzer.analyze("Título\r\n\r\nOutra linha", "f.pdf")
        assertThat(check(crlfBlank, "Parágrafos identificáveis").passed).isTrue()

        val crBlank = analyzer.analyze("Título\r\rOutra linha", "f.pdf")
        assertThat(check(crBlank, "Parágrafos identificáveis").passed).isTrue()
    }

    @Test
    fun `analyze counts words by non whitespace sequences`() {
        val report = analyzer.analyze("Título\num\ndois\ttrês  quatro", "f.pdf")

        assertThat(report.wordCount).isEqualTo(5)
    }

    @Test
    fun `analyze requires at least 200 words for minimum volume check`() {
        fun wordsDocument(totalWords: Int): String =
            "Título Válido\n" + List(totalWords - 2) { "palavra" }.joinToString(" ")

        val below = analyzer.analyze(wordsDocument(199), "f.pdf")
        assertThat(below.wordCount).isEqualTo(199)
        val belowCheck = check(below, "Texto com volume mínimo")
        assertThat(belowCheck.passed).isFalse()
        assertThat(belowCheck.hint).isEqualTo("O texto é muito curto para uma revisão ABNT consistente.")

        val exact = analyzer.analyze(wordsDocument(200), "f.pdf")
        assertThat(exact.wordCount).isEqualTo(200)
        assertThat(check(exact, "Texto com volume mínimo").passed).isTrue()
    }

    @Test
    fun `analyze excerpts collapsed whitespace limited to 900 characters`() {
        val collapsed = analyzer.analyze(
            "Título\nPalavra   com\tmuitos\r\n\r\nespaços",
            "f.pdf"
        )
        assertThat(collapsed.excerpt).isEqualTo("Título Palavra com muitos espaços")

        val long = analyzer.analyze("Título\n" + "palavra ".repeat(200), "f.pdf")
        assertThat(long.excerpt).hasSize(900)
        assertThat(long.excerpt).startsWith("Título palavra")
        assertThat(long.excerpt).doesNotContain("\n")
    }

    @Test
    fun `analyze detects introduction objective conclusion and summary sections`() {
        val complete = analyzer.analyze(
            "Título Válido\nINTRODUÇÃO\nOBJETIVO\nRESUMO\nCONCLUSÃO\nREFERÊNCIAS",
            "f.pdf"
        )
        assertThat(check(complete, "Seção de introdução").passed).isTrue()
        assertThat(check(complete, "Objetivos declarados").passed).isTrue()
        assertThat(check(complete, "Resumo").passed).isTrue()
        assertThat(check(complete, "Conclusão / considerações finais").passed).isTrue()
        assertThat(check(complete, "Seção de referências").passed).isTrue()

        val considerations = analyzer.analyze(
            "Título Válido\nintrodução\nobjetivo\nresumo\nconsiderações finais\nreferências",
            "f.pdf"
        )
        assertThat(check(considerations, "Conclusão / considerações finais").passed).isTrue()

        val partial = analyzer.analyze("Título Válido\nIntrodução e objetivo", "f.pdf")
        assertThat(check(partial, "Seção de introdução").passed).isTrue()
        assertThat(check(partial, "Objetivos declarados").passed).isTrue()
        assertThat(check(partial, "Resumo").passed).isFalse()
        assertThat(check(partial, "Seção de referências").passed).isFalse()
        val conclusion = check(partial, "Conclusão / considerações finais")
        assertThat(conclusion.passed).isFalse()
        assertThat(conclusion.hint)
            .isEqualTo("Inclua CONCLUSÃO ou CONSIDERAÇÕES FINAIS ao final do texto.")
    }

    @Test
    fun `citation check accepts ABNT parenthetical citations with year boundaries`() {
        fun citationPassed(body: String): Boolean {
            val report = analyzer.analyze("Título Válido\n$body", "f.pdf")
            return check(report, "Citações no texto").passed
        }

        assertThat(citationPassed("(SILVA, 2023)")).isTrue()
        assertThat(citationPassed("(SOUZA, 2019, p. 45)")).isTrue()
        assertThat(citationPassed("texto antes (" + "x".repeat(80) + "2023)")).isTrue()
        assertThat(citationPassed("(SILVA, 2023" + "x".repeat(60) + ")")).isTrue()

        assertThat(citationPassed("SILVA, 2023 sem parênteses")).isFalse()
        assertThat(citationPassed("(SILVA, 1899)")).isFalse()
        assertThat(citationPassed("(SILVA, 2023")).isFalse()
        assertThat(citationPassed("(" + "x".repeat(81) + "2023)")).isFalse()
        assertThat(citationPassed("(SILVA, 2023" + "x".repeat(61) + ")")).isFalse()
    }

    @Test
    fun `section numbering check accepts nested numbering with leading spaces`() {
        fun numberingPassed(body: String): Boolean {
            val report = analyzer.analyze("Título Válido\n$body", "f.pdf")
            return check(report, "Numeração de seções").passed
        }

        assertThat(numberingPassed("1 INTRODUÇÃO")).isTrue()
        assertThat(numberingPassed("1.1 Método")).isTrue()
        assertThat(numberingPassed("   2.3.4 Subseção")).isTrue()
        assertThat(numberingPassed("1Introdução")).isFalse()
        assertThat(numberingPassed("(1) Introdução")).isFalse()
    }

    @Test
    fun `paragraph check accepts blank lines or at least eight non empty lines`() {
        fun paragraphCheck(text: String): ReviewCheckDTO =
            check(analyzer.analyze(text, "f.pdf"), "Parágrafos identificáveis")

        val block = paragraphCheck("Título Válido\nParágrafo único sem quebras.")
        assertThat(block.passed).isFalse()
        assertThat(block.hint)
            .isEqualTo("O documento parece um único bloco; separe o texto em parágrafos para melhor legibilidade.")

        val manyLines = paragraphCheck("Título Válido\n" + (1..7).joinToString("\n") { "Linha $it" })
        assertThat(manyLines.passed).isTrue()

        val blankWithSpaces = paragraphCheck("Título Válido\nLinha\n   \nOutra linha")
        assertThat(blankWithSpaces.passed).isTrue()

        val fewLines = paragraphCheck("Título Válido\nLinha\nOutra\nMais uma")
        assertThat(fewLines.passed).isFalse()
    }

    @Test
    fun `first person check allows five matches and rejects six`() {
        fun firstPersonCheck(body: String): ReviewCheckDTO =
            check(analyzer.analyze("Título Válido\n$body", "f.pdf"), "Uso moderado da primeira pessoa")

        val five = firstPersonCheck("eu meu minha nosso nós")
        assertThat(five.passed).isTrue()

        val six = firstPersonCheck("eu meu minha nosso nós nossa")
        assertThat(six.passed).isFalse()
        assertThat(six.hint)
            .isEqualTo("Prefira linguagem impessoal; evite “eu”, “meu”, “nosso” em excesso.")

        val caseAndBoundaries = firstPersonCheck(
            "EU Meu MINHA Nossa Nosso " + "seu neutro europeu ".repeat(5)
        )
        assertThat(caseAndBoundaries.passed).isTrue()
    }

    @Test
    fun `references extraction uses last references heading and filters invalid lines`() {
        val text = buildString {
            append("Título Válido\n")
            append("Menciona referências preliminares no texto introdutório.\n")
            append("LINHA ANTIGA IGNORADA. Obra de Teste. Editora, 2020.\n")
            append("REFERÊNCIAS\n")
            append("SILVA, João. Livro de Teste. São Paulo: Editora Central, 2020.\n")
            append("SILVA, Ana, 2021.\n")
            append("SOUZA, Maria. Obra Sem Data de Publicação. Editora Central.\n")
            append("AUTOR, Obra.\n")
            append("ABREV, 2020\n")
            append("APÊNDICE A: Tabela 2020 com dados\n")
            append("ANEXO I: Documento com dados de 2021\n")
            append("GLOSSÁRIO de termos técnicos 2022\n")
            append("BETA, Autor. Obra Segunda. Editora, 2022.\n")
            append("ALFA, Autor. Obra Primeira. Editora, 2021.")
        }

        val report = analyzer.analyze(text, "f.pdf")

        assertThat(report.references).hasSize(6)
        assertThat(report.references.map { it.citation }).containsExactly(
            "SILVA, João. Livro de Teste. São Paulo: Editora Central, 2020.",
            "SILVA, Ana, 2021.",
            "SOUZA, Maria. Obra Sem Data de Publicação. Editora Central.",
            "AUTOR, Obra.",
            "BETA, Autor. Obra Segunda. Editora, 2022.",
            "ALFA, Autor. Obra Primeira. Editora, 2021."
        )
    }

    @Test
    fun `references map status and hints for valid short and missing year entries`() {
        val text = buildString {
            append("Título Válido\nREFERÊNCIAS\n")
            append("SILVA, João. Livro de Teste. São Paulo: Editora, 2020.\n")
            append("SILVA, Ana, 2021.\n")
            append("SOUZA, Maria. Obra Sem Data de Publicação. Editora Central.\n")
            append("AUTOR, Obra.")
        }

        val report = analyzer.analyze(text, "f.pdf")

        assertThat(report.references).hasSize(4)
        val valid = report.references[0]
        assertThat(valid.status).isEqualTo("Válida")
        assertThat(valid.hint).isNull()

        val shortWithYear = report.references[1]
        assertThat(shortWithYear.status).isEqualTo("Atenção")
        assertThat(shortWithYear.hint)
            .isEqualTo("Referência curta: confira autor, título, editora e ano.")

        val longWithoutYear = report.references[2]
        assertThat(longWithoutYear.status).isEqualTo("Atenção")
        assertThat(longWithoutYear.hint).isEqualTo("Inclua o ano da publicação.")

        val shortWithoutYear = report.references[3]
        assertThat(shortWithoutYear.status).isEqualTo("Atenção")
        assertThat(shortWithoutYear.hint).isEqualTo("Inclua o ano da publicação.")

        assertThat(check(report, "Referências com ano").passed).isTrue()
    }

    @Test
    fun `references check fails without valid references and alphabetical check handles order`() {
        val noReferences = analyzer.analyze("Título Válido\nREFERÊNCIAS\ncurta\nABREV, 2020", "f.pdf")
        assertThat(noReferences.references).isEmpty()
        val yearCheck = check(noReferences, "Referências com ano")
        assertThat(yearCheck.passed).isFalse()
        assertThat(yearCheck.hint).isEqualTo("Nas referências, informe o ano de publicação de cada obra.")
        assertThat(check(noReferences, "Referências em ordem alfabética").passed).isTrue()

        val unsorted = analyzer.analyze(
            "Título Válido\nREFERÊNCIAS\n" +
                "BETA, Autor. Obra Segunda. Editora, 2022.\n" +
                "ALFA, Autor. Obra Primeira. Editora, 2021.",
            "f.pdf"
        )
        val alphabetical = check(unsorted, "Referências em ordem alfabética")
        assertThat(alphabetical.passed).isFalse()
        assertThat(alphabetical.hint)
            .isEqualTo("Ordene as referências alfabeticamente pelo sobrenome do autor.")

        val sorted = analyzer.analyze(
            "Título Válido\nREFERÊNCIAS\n" +
                "ALFA, Autor. Obra Primeira. Editora, 2021.\n" +
                "BETA, Autor. Obra Segunda. Editora, 2022.",
            "f.pdf"
        )
        assertThat(check(sorted, "Referências em ordem alfabética").passed).isTrue()

        val singleReference = analyzer.analyze(
            "Título Válido\nREFERÊNCIAS\nZULU, Autor. Obra Única. Editora, 2020.",
            "f.pdf"
        )
        assertThat(check(singleReference, "Referências em ordem alfabética").passed).isTrue()
    }

    @Test
    fun `references check passes when at least one valid reference has a year`() {
        val report = analyzer.analyze(
            "Título Válido\nREFERÊNCIAS\n" +
                "SEM ANO. Obra sem data.\n" +
                "SILVA, João. Obra com Data. Editora, 2020.",
            "f.pdf"
        )

        assertThat(report.references).hasSize(2)
        assertThat(report.references[0].status).isEqualTo("Atenção")
        assertThat(report.references[0].hint).isEqualTo("Inclua o ano da publicação.")
        assertThat(report.references[1].status).isEqualTo("Válida")
        assertThat(check(report, "Referências com ano").passed).isTrue()
        assertThat(check(report, "Referências em ordem alfabética").passed).isTrue()
    }

    @Test
    fun `references list is limited to forty entries`() {
        val lines = (1..45).joinToString("\n") { index ->
            String.format("AUTOR%02d, Nome. Obra de Teste Numero %d. Editora, 2020.", index, index)
        }
        val report = analyzer.analyze("Título Válido\nREFERÊNCIAS\n$lines", "f.pdf")

        assertThat(report.references).hasSize(40)
        assertThat(report.references.first().citation).startsWith("AUTOR01")
        assertThat(report.references.last().citation).startsWith("AUTOR40")
        assertThat(report.references.map { it.status }).containsOnly("Válida")
    }

    @Test
    fun `suggestions contain only failed check hints once`() {
        val report = analyzer.analyze("Título Válido\nUm texto curto sem elementos ABNT.", "f.pdf")

        val failedHints = report.abntChecks.filter { !it.passed }.mapNotNull { it.hint }
        assertThat(report.suggestions).containsExactlyElementsOf(failedHints.distinct())
        assertThat(report.suggestions).doesNotHaveDuplicates()
    }
}
