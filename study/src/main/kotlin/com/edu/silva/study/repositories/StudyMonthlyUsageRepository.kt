package com.edu.silva.study.repositories

import com.edu.silva.study.domain.entities.StudyMonthlyUsage
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.util.Optional
import java.util.UUID

interface StudyMonthlyUsageRepository : JpaRepository<StudyMonthlyUsage, UUID> {

    fun findByUserIdAndFeatureAndMonth(userId: UUID, feature: String, month: String): Optional<StudyMonthlyUsage>

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
        "select u from StudyMonthlyUsage u " +
            "where u.userId = :userId and u.feature = :feature and u.month = :month"
    )
    fun findForUpdate(
        @Param("userId") userId: UUID,
        @Param("feature") feature: String,
        @Param("month") month: String
    ): Optional<StudyMonthlyUsage>
}
