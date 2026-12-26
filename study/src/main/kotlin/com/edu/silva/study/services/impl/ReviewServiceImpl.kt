package com.edu.silva.study.services.impl

import com.edu.silva.study.domain.dto.responses.ReviewReportResponseDTO
import com.edu.silva.study.domain.enums.StudyCreditFeature
import com.edu.silva.study.infra.exceptions.InvalidRequestException
import com.edu.silva.study.infra.review.AbntAnalyzer
import com.edu.silva.study.infra.review.DocumentTextExtractor
import com.edu.silva.study.services.ReviewService
import com.edu.silva.study.services.StudyCreditsService
import org.springframework.stereotype.Service

@Service
class ReviewServiceImpl(
    private val extractor: DocumentTextExtractor,
    private val analyzer: AbntAnalyzer,
    private val creditsService: StudyCreditsService
) : ReviewService {

    override fun analyzeFile(fileName: String?, bytes: ByteArray): ReviewReportResponseDTO {
        if (bytes.isEmpty()) throw InvalidRequestException("Envie um arquivo PDF ou Word (.docx).")
        return creditsService.withCredit(StudyCreditFeature.ABNT_REVIEW) {
            val text = extractor.extract(fileName, bytes)
            analyze(fileName, text)
        }
    }

    override fun analyzeUrl(url: String): ReviewReportResponseDTO {
        return creditsService.withCredit(StudyCreditFeature.ABNT_REVIEW) {
            val text = extractor.extractUrl(url)
            analyze(url, text)
        }
    }

    private fun analyze(sourceName: String?, text: String): ReviewReportResponseDTO {
        if (text.isBlank()) {
            throw InvalidRequestException(
                "Não foi possível extrair texto do documento. Se for um PDF digitalizado, envie a versão com texto."
            )
        }
        return analyzer.analyze(text, sourceName)
    }
}
