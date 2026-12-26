package com.edu.silva.study.domain.dto.responses

import java.util.UUID

data class StudyFeatureUsageDTO(
    val used: Int,
    val limit: Int
)

data class StudyCreditsFeaturesDTO(
    val abntReview: StudyFeatureUsageDTO,
    val simulation: StudyFeatureUsageDTO
)

data class StudyCreditsSummaryDTO(
    val month: String,
    val timeZone: String,
    val admin: Boolean,
    val features: StudyCreditsFeaturesDTO,
    val creditsBalance: Int,
    val creditPriceCents: Long
)

data class StudyCreditPurchaseResponseDTO(
    val paymentId: UUID,
    val url: String,
    val amountCents: Long,
    val currency: String,
    val status: String
)

data class StudyCreditConfirmResponseDTO(
    val purchaseId: UUID,
    val credited: Boolean,
    val creditsBalance: Int
)

/**
 * Corpo padrão de erro HTTP 402 para limites de plano (mesmo contrato de finances).
 */
data class PlanLimitExceededResponse(
    val code: String,
    val feature: String,
    val limit: Int,
    val current: Int?,
    val message: String
)
