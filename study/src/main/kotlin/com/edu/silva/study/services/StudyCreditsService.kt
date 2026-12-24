package com.edu.silva.study.services

import com.edu.silva.study.domain.dto.requests.StudyCreditConfirmRequestDTO
import com.edu.silva.study.domain.dto.requests.StudyCreditPurchaseRequestDTO
import com.edu.silva.study.domain.dto.responses.StudyCreditConfirmResponseDTO
import com.edu.silva.study.domain.dto.responses.StudyCreditPurchaseResponseDTO
import com.edu.silva.study.domain.dto.responses.StudyCreditsSummaryDTO
import com.edu.silva.study.domain.enums.StudyCreditFeature

interface StudyCreditsService {
    fun getSummary(): StudyCreditsSummaryDTO
    fun createPurchase(request: StudyCreditPurchaseRequestDTO?): StudyCreditPurchaseResponseDTO
    fun confirmPurchase(request: StudyCreditConfirmRequestDTO?): StudyCreditConfirmResponseDTO

    /**
     * Executa [action] respeitando a cota mensal free e os créditos avulsos.
     * Em falha da ação, a cota/crédito reservado é estornado (nada é consumido).
     */
    fun <T> withCredit(feature: StudyCreditFeature, action: () -> T): T
}
