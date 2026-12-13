package com.edu.silva.study.infra.review

import com.edu.silva.study.domain.dto.responses.ReviewCheckDTO
import com.edu.silva.study.domain.dto.responses.ReviewReferenceDTO
import com.edu.silva.study.domain.dto.responses.ReviewReportResponseDTO
import org.springframework.stereotype.Component

/**
 * Análise determinística de formatação/estrutura ABNT sobre o texto extraído.
 * Não faz comparação com base externa (plágio); apenas confere elementos observáveis.
 */
@Component
class AbntAnalyzer {

    fun analyze(text: String, fileName: String?): ReviewReportResponseDTO {
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n').trim()
        val upper = normalized.uppercase()
        val nonEmptyLines = normalized.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        val hasParagraphBreaks = Regex("\n\\s*\n").containsMatchIn(normalized)
        val wordCount = Regex("\\S+").findAll(normalized).count()
        val title = extractTitle(normalized)
        val references = extractReferences(normalized)

        val checks = mutableListOf<ReviewCheckDTO>()
        checks += check("Título identificado", title.length in 5..200,
            "Inclua um título claro no início do documento.")
        checks += check("Seção de introdução", upper.contains("INTRODUÇÃO"),
            "Adicione uma seção INTRODUÇÃO com o tema e os objetivos do trabalho.")
        checks += check("Objetivos declarados", upper.contains("OBJETIVO"),
            "Deixe explícito o objetivo do trabalho na introdução.")
        checks += check("Conclusão / considerações finais",
            upper.contains("CONCLUSÃO") || upper.contains("CONSIDERAÇÕES FINAIS"),
            "Inclua CONCLUSÃO ou CONSIDERAÇÕES FINAIS ao final do texto.")
        checks += check("Resumo", upper.contains("RESUMO"),
            "Inclua um RESUMO (e, se houver, ABSTRACT) com palavras-chave.")
        checks += check("Seção de referências", upper.contains("REFERÊNCIAS"),
            "Inclua a seção REFERÊNCIAS ao final do trabalho.")
        checks += check("Citações no texto",
            Regex("\\([^()]{0,80}(19|20)\\d{2}[^()]{0,60}\\)").containsMatchIn(normalized),
            "Use citações no padrão ABNT, por exemplo (SILVA, 2023).")
        checks += check("Referências com ano", references.isNotEmpty() && references.any { hasYear(it.citation) },
            "Nas referências, informe o ano de publicação de cada obra.")
        checks += check("Referências em ordem alfabética", references.size < 2 || isAlphabetical(references),
            "Ordene as referências alfabeticamente pelo sobrenome do autor.")
        checks += check("Numeração de seções",
            Regex("(?m)^\\s*\\d+(\\.\\d+)*\\s+\\S").containsMatchIn(normalized),
            "Numere as seções (ex.: 1 INTRODUÇÃO, 2 DESENVOLVIMENTO...).")
        checks += check("Parágrafos identificáveis", hasParagraphBreaks || nonEmptyLines.size >= 8,
            "O documento parece um único bloco; separe o texto em parágrafos para melhor legibilidade.")
        checks += check("Uso moderado da primeira pessoa", firstPersonCount(normalized) <= 5,
            "Prefira linguagem impessoal; evite “eu”, “meu”, “nosso” em excesso.")
        checks += check("Texto com volume mínimo", wordCount >= 200,
            "O texto é muito curto para uma revisão ABNT consistente.")

        val suggestions = checks.filter { !it.passed }.mapNotNull { it.hint }.distinct()
        val excerpt = normalized.replace(Regex("\\s+"), " ").take(900)

        return ReviewReportResponseDTO(
            documentTitle = title.ifBlank { fileName ?: "Documento" },
            fileName = fileName,
            wordCount = wordCount,
            characterCount = normalized.length,
            excerpt = excerpt,
            abntChecks = checks,
            references = references.take(MAX_REFERENCES),
            suggestions = suggestions
        )
    }

    private fun check(label: String, passed: Boolean, hint: String): ReviewCheckDTO {
        return ReviewCheckDTO(label = label, passed = passed, hint = if (passed) null else hint)
    }

    private fun extractTitle(text: String): String {
        return text.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
            ?.take(140)
            .orEmpty()
    }

    private fun extractReferences(text: String): List<ReviewReferenceDTO> {
        val heading = Regex("(?iu)refer[êe]ncias").findAll(text).lastOrNull() ?: return emptyList()
        val body = text.substring(heading.range.last + 1)
        return body.lineSequence()
            .map { it.trim() }
            .filter { it.length >= 12 }
            .filter { !it.matches(Regex("(?iu)(ap[êe]ndice|anexo|gloss[áa]rio).*")) }
            .take(MAX_REFERENCES)
            .map { citation ->
                val valid = hasYear(citation) && citation.length >= 25
                ReviewReferenceDTO(
                    citation = citation,
                    status = if (valid) "Válida" else "Atenção",
                    hint = when {
                        !hasYear(citation) -> "Inclua o ano da publicação."
                        citation.length < 25 -> "Referência curta: confira autor, título, editora e ano."
                        else -> null
                    }
                )
            }
            .toList()
    }

    private fun hasYear(value: String): Boolean {
        return Regex("\\b(19|20)\\d{2}\\b").containsMatchIn(value)
    }

    private fun isAlphabetical(references: List<ReviewReferenceDTO>): Boolean {
        val keys = references.map { it.citation.trim().uppercase() }
        return keys == keys.sorted()
    }

    private fun firstPersonCount(text: String): Int {
        return Regex("(?iu)\\b(eu|meu|minha|meus|minhas|n[óo]s|nosso|nossa|nossos|nossas)\\b")
            .findAll(text)
            .count()
    }

    private companion object {
        const val MAX_REFERENCES = 40
    }
}
