package com.silva.edu.finances.repositories;

import com.silva.edu.finances.domain.entities.MonthlyGoal;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MonthlyGoalRepository extends JpaRepository<MonthlyGoal, UUID> {
    Optional<MonthlyGoal> findByIdAndUserId(UUID id, UUID userId);
    Page<MonthlyGoal> findAllByUserIdAndAccountIdAndActiveTrueOrderByPausedAscTitleAsc(
            UUID userId, String accountId, Pageable pageable);
    @org.springframework.data.jpa.repository.Query("select coalesce(sum(g.initialBalance), 0) from MonthlyGoal g where g.userId = :userId and g.accountId = :accountId")
    java.math.BigDecimal sumInitialBalances(@org.springframework.data.repository.query.Param("userId") UUID userId,
            @org.springframework.data.repository.query.Param("accountId") String accountId);
    Optional<MonthlyGoal> findFirstByUserIdAndAccountIdAndReserveTrue(UUID userId, String accountId);
    List<MonthlyGoal> findAllByUserIdAndAccountIdAndReserveTrue(UUID userId, String accountId);
}
