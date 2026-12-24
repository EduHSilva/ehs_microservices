package com.edu.silva.study.services.impl

import com.edu.silva.study.domain.dto.requests.StudyCreditConfirmRequestDTO
import com.edu.silva.study.domain.dto.requests.StudyCreditPurchaseRequestDTO
import com.edu.silva.study.domain.dto.responses.StudyCreditConfirmResponseDTO
import com.edu.silva.study.domain.dto.responses.StudyCreditPurchaseResponseDTO
import com.edu.silva.study.domain.dto.responses.StudyCreditsFeaturesDTO
import com.edu.silva.study.domain.dto.responses.StudyCreditsSummaryDTO
import com.edu.silva.study.domain.dto.responses.StudyFeatureUsageDTO
import com.edu.silva.study.domain.enums.StudyCreditFeature
import com.edu.silva.study.services.StudyCreditsService

/** Stub para testes unitários existentes: sempre permite a ação, sem tocar em cota/créditos. */
class StubStudyCreditsService : StudyCreditsService {
    override fun getSummary(): StudyCreditsSummaryDTO = StudyCreditsSummaryDTO(
        month = "2026-01",
        timeZone = "America/Sao_Paulo",
        admin = false,
        features = StudyCreditsFeaturesDTO(
            abntReview = StudyFeatureUsageDTO(0, 1),
            simulation = StudyFeatureUsageDTO(0, 1)
        ),
        creditsBalance = 0,
        creditPriceCents = 500
    )

    override fun createPurchase(request: StudyCreditPurchaseRequestDTO?): StudyCreditPurchaseResponseDTO =
        throw UnsupportedOperationException("not used")

    override fun confirmPurchase(request: StudyCreditConfirmRequestDTO?): StudyCreditConfirmResponseDTO =
        throw UnsupportedOperationException("not used")

    override fun <T> withCredit(feature: StudyCreditFeature, action: () -> T): T = action()
}
