package com.edu.silva.study.services

import com.edu.silva.study.domain.enums.StudyCreditFeature
import java.util.UUID

data class CreditReservation(
    val userId: UUID,
    val feature: StudyCreditFeature,
    val month: String,
    val source: CreditSource,
    val ledgerId: UUID? = null
)

enum class CreditSource {
    QUOTA,
    CREDIT,
    ADMIN
}

data class CreditPurchaseResult(
    val purchaseId: UUID,
    val credited: Boolean,
    val creditsBalance: Int
)
