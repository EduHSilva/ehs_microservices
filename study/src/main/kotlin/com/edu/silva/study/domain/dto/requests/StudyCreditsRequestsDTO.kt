package com.edu.silva.study.domain.dto.requests

import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "Parâmetros opcionais da compra de crédito avulso de estudo.")
data class StudyCreditPurchaseRequestDTO(
    @field:Schema(description = "URL http(s) para retorno após o Stripe Checkout.", example = "https://app.example.com/study/credits")
    val returnUrl: String? = null
)

data class StudyCreditConfirmRequestDTO(
    val purchaseId: UUID? = null,
    val userId: UUID? = null,
    val amountCents: Long? = null,
    val currency: String? = null,
    val paidAt: String? = null
)
