package com.edu.silva.study.infra.config

import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component

@Component
class StudyCreditsProperties(
    @Value("\${study.credits.free-review-limit:1}") val freeReviewLimit: Int,
    @Value("\${study.credits.free-simulation-limit:1}") val freeSimulationLimit: Int,
    @Value("\${study.credits.credit-price-cents:500}") val creditPriceCents: Long,
    @Value("\${study.credits.time-zone:America/Sao_Paulo}") val timeZone: String,
    @Value("\${study.payments.service-url:http://localhost:8282}") val paymentsServiceUrl: String,
    @Value("\${study.internal-token:}") val internalToken: String
) {
    fun monthlyLimit(feature: com.edu.silva.study.domain.enums.StudyCreditFeature): Int = when (feature) {
        com.edu.silva.study.domain.enums.StudyCreditFeature.ABNT_REVIEW -> freeReviewLimit
        com.edu.silva.study.domain.enums.StudyCreditFeature.SIMULATION -> freeSimulationLimit
    }
}
