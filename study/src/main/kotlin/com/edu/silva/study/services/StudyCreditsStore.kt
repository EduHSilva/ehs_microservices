package com.edu.silva.study.services

import com.edu.silva.study.domain.enums.StudyCreditFeature
import com.edu.silva.study.domain.entities.StudyCreditAccount
import com.edu.silva.study.domain.entities.StudyCreditLedger
import com.edu.silva.study.domain.entities.StudyMonthlyUsage
import com.edu.silva.study.infra.exceptions.ConflictException
import com.edu.silva.study.infra.exceptions.PlanLimitExceededException
import com.edu.silva.study.repositories.StudyCreditAccountRepository
import com.edu.silva.study.repositories.StudyCreditLedgerRepository
import com.edu.silva.study.repositories.StudyMonthlyUsageRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

/**
 * Operações atômicas de cota mensal e saldo de créditos.
 * Não executa a ação de negócio: apenas reserva/estorna (gate) e credita compras.
 */
@Service
class StudyCreditsStore(
    private val monthlyUsageRepository: StudyMonthlyUsageRepository,
    private val accountRepository: StudyCreditAccountRepository,
    private val ledgerRepository: StudyCreditLedgerRepository
) {

    @Transactional
    fun reserve(userId: UUID, feature: StudyCreditFeature, month: String, limit: Int): CreditReservation {
        val usage = monthlyUsageRepository.findForUpdate(userId, feature.key, month)
            .orElseGet { StudyMonthlyUsage(userId = userId, feature = feature.key, month = month, usedCount = 0) }
        val used = usage.usedCount
        if (used < limit) {
            usage.usedCount = used + 1
            monthlyUsageRepository.saveAndFlush(usage)
            return CreditReservation(userId, feature, month, CreditSource.QUOTA)
        }

        val account = accountRepository.findForUpdate(userId).orElse(null)
        if (account != null && account.balance > 0) {
            account.balance -= 1
            accountRepository.saveAndFlush(account)
            val ledger = ledgerRepository.saveAndFlush(
                StudyCreditLedger(
                    userId = userId,
                    delta = -1,
                    type = StudyCreditLedger.TYPE_CONSUME,
                    feature = feature.key
                )
            )
            return CreditReservation(userId, feature, month, CreditSource.CREDIT, ledger.id)
        }

        throw PlanLimitExceededException(
            feature = feature.key,
            limit = limit,
            current = used,
            message = limitMessage(feature, limit)
        )
    }

    @Transactional
    fun release(reservation: CreditReservation) {
        when (reservation.source) {
            CreditSource.ADMIN -> Unit
            CreditSource.QUOTA -> {
                val usage = monthlyUsageRepository
                    .findForUpdate(reservation.userId, reservation.feature.key, reservation.month)
                    .orElse(null) ?: return
                if (usage.usedCount > 0) {
                    usage.usedCount -= 1
                    monthlyUsageRepository.saveAndFlush(usage)
                }
            }
            CreditSource.CREDIT -> {
                val account = accountRepository.findForUpdate(reservation.userId)
                    .orElseGet { StudyCreditAccount(userId = reservation.userId, balance = 0) }
                account.balance += 1
                accountRepository.saveAndFlush(account)
                reservation.ledgerId?.let { ledgerId ->
                    ledgerRepository.deleteById(ledgerId)
                    ledgerRepository.flush()
                }
            }
        }
    }

    @Transactional
    fun creditPurchase(userId: UUID, purchaseId: UUID): CreditPurchaseResult {
        val existingAccount = accountRepository.findForUpdate(userId).orElse(null)
        if (existingAccount != null) {
            val existingLedger = ledgerRepository.findByPurchaseId(purchaseId)
            if (existingLedger.isPresent) {
                ensureSameOwner(existingLedger.get(), userId)
                return CreditPurchaseResult(purchaseId, credited = false, creditsBalance = existingAccount.balance)
            }
            existingAccount.balance += 1
            accountRepository.saveAndFlush(existingAccount)
            ledgerRepository.saveAndFlush(
                StudyCreditLedger(
                    userId = userId,
                    delta = 1,
                    type = StudyCreditLedger.TYPE_PURCHASE,
                    purchaseId = purchaseId
                )
            )
            return CreditPurchaseResult(purchaseId, credited = true, creditsBalance = existingAccount.balance)
        }

        val existingLedger = ledgerRepository.findByPurchaseId(purchaseId)
        if (existingLedger.isPresent) {
            ensureSameOwner(existingLedger.get(), userId)
            return CreditPurchaseResult(purchaseId, credited = false, creditsBalance = 0)
        }

        val savedAccount = accountRepository.saveAndFlush(StudyCreditAccount(userId = userId, balance = 1))
        ledgerRepository.saveAndFlush(
            StudyCreditLedger(
                userId = userId,
                delta = 1,
                type = StudyCreditLedger.TYPE_PURCHASE,
                purchaseId = purchaseId
            )
        )
        return CreditPurchaseResult(purchaseId, credited = true, creditsBalance = savedAccount.balance)
    }

    @Transactional(readOnly = true)
    fun usedCount(userId: UUID, feature: StudyCreditFeature, month: String): Int =
        monthlyUsageRepository.findByUserIdAndFeatureAndMonth(userId, feature.key, month)
            .map { it.usedCount }
            .orElse(0)

    @Transactional(readOnly = true)
    fun balance(userId: UUID): Int =
        accountRepository.findById(userId).map { it.balance }.orElse(0)

    private fun ensureSameOwner(ledger: StudyCreditLedger, userId: UUID) {
        if (ledger.userId != userId) {
            throw ConflictException("Compra já creditada para outro usuário")
        }
    }

    private fun limitMessage(feature: StudyCreditFeature, limit: Int): String = when (feature) {
        StudyCreditFeature.ABNT_REVIEW ->
            "Limite gratuito mensal de $limit revisão(ões) ABNT atingido. Compre um crédito avulso para continuar."
        StudyCreditFeature.SIMULATION ->
            "Limite gratuito mensal de $limit simulado(s) atingido. Compre um crédito avulso para continuar."
    }
}
