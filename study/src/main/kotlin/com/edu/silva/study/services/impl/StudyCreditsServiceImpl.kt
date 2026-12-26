package com.edu.silva.study.services.impl

import com.edu.silva.study.domain.dto.requests.StudyCreditConfirmRequestDTO
import com.edu.silva.study.domain.dto.requests.StudyCreditPurchaseRequestDTO
import com.edu.silva.study.domain.dto.responses.StudyCreditConfirmResponseDTO
import com.edu.silva.study.domain.dto.responses.StudyCreditPurchaseResponseDTO
import com.edu.silva.study.domain.dto.responses.StudyCreditsFeaturesDTO
import com.edu.silva.study.domain.dto.responses.StudyCreditsSummaryDTO
import com.edu.silva.study.domain.dto.responses.StudyFeatureUsageDTO
import com.edu.silva.study.domain.enums.StudyCreditFeature
import com.edu.silva.study.infra.config.StudyCreditsProperties
import com.edu.silva.study.infra.config.UserContext
import com.edu.silva.study.infra.exceptions.InvalidRequestException
import com.edu.silva.study.services.CreditReservation
import com.edu.silva.study.services.CreditSource
import com.edu.silva.study.services.PaymentsClient
import com.edu.silva.study.services.StudyCreditsService
import com.edu.silva.study.services.StudyCreditsStore
import org.slf4j.LoggerFactory
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.stereotype.Service
import java.net.URI
import java.time.Clock
import java.time.YearMonth
import java.time.ZoneId
import java.util.UUID

@Service
class StudyCreditsServiceImpl(
    private val store: StudyCreditsStore,
    private val properties: StudyCreditsProperties,
    private val paymentsClient: PaymentsClient,
    private val clock: Clock
) : StudyCreditsService {

    private val log = LoggerFactory.getLogger(javaClass)

    override fun getSummary(): StudyCreditsSummaryDTO {
        val userId = UserContext.getUser()
        val month = currentMonth()
        val reviewLimit = properties.monthlyLimit(StudyCreditFeature.ABNT_REVIEW)
        val simulationLimit = properties.monthlyLimit(StudyCreditFeature.SIMULATION)
        val reviewUsed = store.usedCount(userId, StudyCreditFeature.ABNT_REVIEW, month)
        val simulationUsed = store.usedCount(userId, StudyCreditFeature.SIMULATION, month)
        return StudyCreditsSummaryDTO(
            month = month,
            timeZone = properties.timeZone,
            admin = UserContext.isAdmin(),
            features = StudyCreditsFeaturesDTO(
                abntReview = StudyFeatureUsageDTO(used = reviewUsed, limit = reviewLimit),
                simulation = StudyFeatureUsageDTO(used = simulationUsed, limit = simulationLimit)
            ),
            creditsBalance = store.balance(userId),
            creditPriceCents = properties.creditPriceCents
        )
    }

    override fun createPurchase(request: StudyCreditPurchaseRequestDTO?): StudyCreditPurchaseResponseDTO {
        val userId = UserContext.getUser()
        val returnUrl = normalizeReturnUrl(request?.returnUrl)
        return paymentsClient.createCreditPurchase(userId, returnUrl)
    }

    override fun confirmPurchase(request: StudyCreditConfirmRequestDTO?): StudyCreditConfirmResponseDTO {
        if (request == null) throw InvalidRequestException("Requisição inválida")
        val purchaseId = request.purchaseId ?: throw InvalidRequestException("purchaseId é obrigatório")
        val userId = request.userId ?: throw InvalidRequestException("userId é obrigatório")
        val amountCents = request.amountCents
            ?: throw InvalidRequestException("amountCents é obrigatório")
        val currency = request.currency?.trim()
            ?: throw InvalidRequestException("currency é obrigatória")
        if (amountCents != properties.creditPriceCents) {
            throw InvalidRequestException("Valor divergente para crédito de estudo")
        }
        if (!currency.equals("BRL", ignoreCase = true)) {
            throw InvalidRequestException("Moeda não suportada: apenas BRL")
        }

        val result = retryOnConflict { store.creditPurchase(userId, purchaseId) }
        return StudyCreditConfirmResponseDTO(
            purchaseId = result.purchaseId,
            credited = result.credited,
            creditsBalance = result.creditsBalance
        )
    }

    override fun <T> withCredit(feature: StudyCreditFeature, action: () -> T): T {
        val userId = UserContext.getUser()
        if (UserContext.isAdmin()) {
            return action()
        }
        val month = currentMonth()
        val limit = properties.monthlyLimit(feature)
        val reservation = reserveWithRetry(userId, feature, month, limit)
        try {
            return action()
        } catch (t: Throwable) {
            try {
                store.release(reservation)
            } catch (releaseError: RuntimeException) {
                log.error("Failed to release study credit reservation for feature={}", feature.key, releaseError)
                t.addSuppressed(releaseError)
            }
            throw t
        }
    }

    private fun reserveWithRetry(
        userId: UUID,
        feature: StudyCreditFeature,
        month: String,
        limit: Int
    ): CreditReservation {
        var attempt = 0
        while (true) {
            try {
                return store.reserve(userId, feature, month, limit)
            } catch (e: DataIntegrityViolationException) {
                attempt++
                if (attempt >= 2) throw e
            }
        }
    }

    private fun <T> retryOnConflict(action: () -> T): T {
        var attempt = 0
        while (true) {
            try {
                return action()
            } catch (e: DataIntegrityViolationException) {
                attempt++
                if (attempt >= 2) throw e
            }
        }
    }

    private fun currentMonth(): String {
        val zone = ZoneId.of(properties.timeZone)
        return YearMonth.now(clock.withZone(zone)).toString()
    }

    private fun normalizeReturnUrl(raw: String?): String? {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return null
        if (value.length > 2048) {
            throw InvalidRequestException("returnUrl excede 2048 caracteres")
        }
        try {
            val uri = URI.create(value)
            val scheme = uri.scheme
            if (scheme == null || (scheme != "http" && scheme != "https") || uri.host == null) {
                throw InvalidRequestException("returnUrl inválida")
            }
        } catch (e: IllegalArgumentException) {
            throw InvalidRequestException("returnUrl inválida")
        }
        return value
    }
}
