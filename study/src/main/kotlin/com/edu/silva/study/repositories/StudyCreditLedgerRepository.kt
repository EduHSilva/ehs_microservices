package com.edu.silva.study.repositories

import com.edu.silva.study.domain.entities.StudyCreditLedger
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.util.Optional
import java.util.UUID

interface StudyCreditLedgerRepository : JpaRepository<StudyCreditLedger, UUID> {

    fun findByPurchaseId(purchaseId: UUID): Optional<StudyCreditLedger>

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from StudyCreditLedger l where l.purchaseId = :purchaseId")
    fun findByPurchaseIdForUpdate(@Param("purchaseId") purchaseId: UUID): Optional<StudyCreditLedger>
}
