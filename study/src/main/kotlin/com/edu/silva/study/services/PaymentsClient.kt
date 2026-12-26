package com.edu.silva.study.services

import com.edu.silva.study.domain.dto.responses.StudyCreditPurchaseResponseDTO
import java.util.UUID

interface PaymentsClient {
    fun createCreditPurchase(userId: UUID, returnUrl: String?): StudyCreditPurchaseResponseDTO
}
