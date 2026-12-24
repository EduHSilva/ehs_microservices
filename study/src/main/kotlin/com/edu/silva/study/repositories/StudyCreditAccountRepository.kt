package com.edu.silva.study.repositories

import com.edu.silva.study.domain.entities.StudyCreditAccount
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.util.Optional
import java.util.UUID

interface StudyCreditAccountRepository : JpaRepository<StudyCreditAccount, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from StudyCreditAccount a where a.userId = :userId")
    fun findForUpdate(@Param("userId") userId: UUID): Optional<StudyCreditAccount>
}
