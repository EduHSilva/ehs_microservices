package com.edu.silva.study.domain.dto.requests

import java.util.UUID

data class StudyCreditPurchaseRequestDTO(
    val returnUrl: String? = null
)

data class StudyCreditConfirmRequestDTO(
    val purchaseId: UUID? = null,
    val userId: UUID? = null,
    val amountCents: Long? = null,
    val currency: String? = null,
    val paidAt: String? = null
)
