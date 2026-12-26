package com.edu.silva.study.domain.dto.responses

import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "Uso e limite mensal de uma feature do Estudo.")
data class StudyFeatureUsageDTO(
    @field:Schema(description = "Quantidade usada no mês corrente.")
    val used: Int,
    @field:Schema(description = "Limite mensal do plano free.")
    val limit: Int
)

@Schema(description = "Uso mensal das features sujeitas a cota free.")
data class StudyCreditsFeaturesDTO(
    val abntReview: StudyFeatureUsageDTO,
    val simulation: StudyFeatureUsageDTO
)

@Schema(description = "Resumo de cotas mensais e saldo de créditos avulsos do usuário.")
data class StudyCreditsSummaryDTO(
    @field:Schema(description = "Mês de referência no formato YYYY-MM.", example = "2026-12")
    val month: String,
    @field:Schema(description = "Fuso usado para calcular o mês de referência.", example = "America/Sao_Paulo")
    val timeZone: String,
    @field:Schema(description = "Indica usuário ADMIN (sem limites de cota).")
    val admin: Boolean,
    val features: StudyCreditsFeaturesDTO,
    @field:Schema(description = "Saldo de créditos avulsos disponíveis; não expiram.")
    val creditsBalance: Int,
    @field:Schema(description = "Preço de um crédito avulso em centavos.", example = "500")
    val creditPriceCents: Long
)

@Schema(description = "Link de pagamento criado para compra de crédito avulso.")
data class StudyCreditPurchaseResponseDTO(
    val paymentId: UUID,
    @field:Schema(description = "URL do Stripe Checkout/Payment Link.")
    val url: String,
    @field:Schema(description = "Valor em centavos.", example = "500")
    val amountCents: Long,
    @field:Schema(description = "Moeda.", example = "BRL")
    val currency: String,
    @field:Schema(description = "Status da compra no payments.", example = "PENDING")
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
@Schema(description = "Bloqueio de limite/cota mensal do plano (HTTP 402).")
data class PlanLimitExceededResponse(
    @field:Schema(example = "PLAN_LIMIT_EXCEEDED")
    val code: String,
    @field:Schema(description = "Feature bloqueada, ex.: simulation ou abntReview", example = "simulation")
    val feature: String,
    @field:Schema(description = "Limite do plano.", example = "1")
    val limit: Int,
    @field:Schema(description = "Uso atual.", example = "1")
    val current: Int?,
    val message: String
)
