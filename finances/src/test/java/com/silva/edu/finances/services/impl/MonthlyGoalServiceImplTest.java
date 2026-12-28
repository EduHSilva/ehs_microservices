package com.silva.edu.finances.services.impl;

import com.silva.edu.finances.domain.dtos.request.GoalContributionRequest;
import com.silva.edu.finances.domain.dtos.request.MonthlyGoalRequest;
import com.silva.edu.finances.domain.dtos.response.MonthlyGoalResponse;
import com.silva.edu.finances.domain.dtos.response.MonthlyGoalSummaryResponse;
import com.silva.edu.finances.domain.entities.Category;
import com.silva.edu.finances.domain.entities.GoalContribution;
import com.silva.edu.finances.domain.entities.MonthlyGoal;
import com.silva.edu.finances.domain.entities.Transaction;
import com.silva.edu.finances.domain.enums.GoalMode;
import com.silva.edu.finances.domain.enums.TransactionEntryType;
import com.silva.edu.finances.domain.enums.TransactionStatus;
import com.silva.edu.finances.infra.config.UserContext;
import com.silva.edu.finances.infra.exceptions.CustomExceptions;
import com.silva.edu.finances.repositories.GoalContributionRepository;
import com.silva.edu.finances.repositories.MonthlyGoalRepository;
import com.silva.edu.finances.repositories.TransactionRepository;
import com.silva.edu.finances.services.CategoryService;
import com.silva.edu.finances.services.FinanceAccountService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MonthlyGoalServiceImplTest {
    @Mock private MonthlyGoalRepository goals;
    @Mock private GoalContributionRepository contributions;
    @Mock private TransactionRepository transactions;
    @Mock private FinanceAccountService accountService;
    @Mock private CategoryService categories;
    @InjectMocks private MonthlyGoalServiceImpl service;

    private final UUID userId = UUID.randomUUID();
    private final UUID goalId = UUID.randomUUID();
    private final String accountId = "PF-" + userId;

    @AfterEach
    void clearUser() {
        UserContext.clear();
    }

    @Test
    void adjustmentContributionDoesNotCreateTransaction() {
        UserContext.setUser(userId);
        MonthlyGoal goal = goal();
        when(goals.findById(goalId)).thenReturn(Optional.of(goal));

        service.contribute(goalId, new GoalContributionRequest(
                BigDecimal.valueOf(75), LocalDate.of(2026, 11, 10), null, true));

        ArgumentCaptor<GoalContribution> captor = ArgumentCaptor.forClass(GoalContribution.class);
        verify(contributions).save(captor.capture());
        GoalContribution saved = captor.getValue();
        assertThat(saved.isAdjustment()).isTrue();
        assertThat(saved.isAutoCreated()).isFalse();
        assertThat(saved.getTransactionId()).isNull();
        verify(transactions, never()).save(any());
    }

    @Test
    void summaryCountsAdjustmentsInSavedButNotInRealized() {
        UserContext.setUser(userId);
        MonthlyGoal goal = goal();
        goal.setInitialBalance(BigDecimal.valueOf(100));
        goal.setObjective(BigDecimal.valueOf(10000));
        when(goals.findById(goalId)).thenReturn(Optional.of(goal));
        when(transactions.sumConfirmedIncome(eq(userId), eq(accountId), any(), any()))
                .thenReturn(BigDecimal.valueOf(1000));
        when(contributions.sumRealizedForGoalAndPeriod(eq(goalId), eq(userId), any(), any()))
                .thenReturn(BigDecimal.valueOf(200));
        when(contributions.sumForGoalAndPeriod(eq(goalId), eq(userId), any(), any()))
                .thenReturn(BigDecimal.valueOf(500));

        MonthlyGoalSummaryResponse summary = service.summary(goalId, "2026-11");

        assertThat(summary.realized()).isEqualByComparingTo(BigDecimal.valueOf(200));
        assertThat(summary.progress()).isEqualByComparingTo(BigDecimal.valueOf(40));
        assertThat(summary.saved()).isEqualByComparingTo(BigDecimal.valueOf(600));
        assertThat(summary.objectiveProgress()).isEqualByComparingTo(BigDecimal.valueOf(6));
    }

    @Test
    void deleteRejectsGoalWithBalance() {
        UserContext.setUser(userId);
        MonthlyGoal goal = goal();
        goal.setInitialBalance(BigDecimal.valueOf(100));
        when(goals.findById(goalId)).thenReturn(Optional.of(goal));
        when(contributions.sumForGoalAndPeriod(eq(goalId), eq(userId), any(), any()))
                .thenReturn(BigDecimal.ZERO);

        assertThatThrownBy(() -> service.delete(goalId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("zero balance");
        verify(goals, never()).delete(any());
    }

    @Test
    void deleteAllowsZeroBalanceGoal() {
        UserContext.setUser(userId);
        MonthlyGoal goal = goal();
        when(goals.findById(goalId)).thenReturn(Optional.of(goal));
        when(contributions.sumForGoalAndPeriod(eq(goalId), eq(userId), any(), any()))
                .thenReturn(BigDecimal.ZERO);
        when(contributions.findAllByGoalIdAndUserId(goalId, userId)).thenReturn(List.of());

        service.delete(goalId);

        verify(contributions).deleteAllByGoalIdAndUserId(goalId, userId);
        verify(goals).delete(goal);
    }

    @Test
    void archiveRejectsGoalWithBalance() {
        UserContext.setUser(userId);
        MonthlyGoal goal = goal();
        goal.setInitialBalance(BigDecimal.valueOf(100));
        when(goals.findById(goalId)).thenReturn(Optional.of(goal));
        when(contributions.sumForGoalAndPeriod(eq(goalId), eq(userId), any(), any()))
                .thenReturn(BigDecimal.ZERO);
        MonthlyGoalRequest request = request(false, false);

        assertThatThrownBy(() -> service.update(goalId, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("zero balance");
        verify(goals, never()).save(any());
    }

    @Test
    void updateMarksGoalPaused() {
        UserContext.setUser(userId);
        MonthlyGoal goal = goal();
        when(goals.findById(goalId)).thenReturn(Optional.of(goal));
        when(goals.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        service.update(goalId, request(true, true));

        ArgumentCaptor<MonthlyGoal> captor = ArgumentCaptor.forClass(MonthlyGoal.class);
        verify(goals).save(captor.capture());
        assertThat(captor.getValue().isPaused()).isTrue();
    }

    @Test
    void listDelegatesOwnerAccountAndPageable() {
        MonthlyGoal goal = goal();
        goal.setObjective(BigDecimal.valueOf(1000));
        goal.setReserve(true);
        when(accountService.ownerOf(accountId)).thenReturn(userId);
        when(goals.findAllByUserIdAndAccountIdAndActiveTrueOrderByPausedAscTitleAsc(
                eq(userId), eq(accountId), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(goal)));

        Page<MonthlyGoalResponse> result = service.list(accountId, 1, 15);

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(goals).findAllByUserIdAndAccountIdAndActiveTrueOrderByPausedAscTitleAsc(
                eq(userId), eq(accountId), captor.capture());
        assertThat(captor.getValue().getPageNumber()).isEqualTo(1);
        assertThat(captor.getValue().getPageSize()).isEqualTo(15);
        assertThat(result.getContent()).hasSize(1);
        MonthlyGoalResponse response = result.getContent().get(0);
        assertThat(response.id()).isEqualTo(goalId);
        assertThat(response.accountId()).isEqualTo(accountId);
        assertThat(response.title()).isEqualTo("Reserva");
        assertThat(response.mode()).isEqualTo(GoalMode.FIXED);
        assertThat(response.amount()).isEqualByComparingTo(BigDecimal.valueOf(500));
        assertThat(response.initialBalance()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(response.objective()).isEqualByComparingTo(BigDecimal.valueOf(1000));
        assertThat(response.periodMonth()).isEqualTo("2026-11");
        assertThat(response.active()).isTrue();
        assertThat(response.paused()).isFalse();
        assertThat(response.reserve()).isTrue();
    }

    @Test
    void createRejectsIncomePercentageAboveHundred() {
        MonthlyGoalRequest request = new MonthlyGoalRequest("Reserva", accountId, GoalMode.PERCENT_INCOME,
                BigDecimal.valueOf(101), BigDecimal.ZERO, null, "2026-11", true, false, false);

        assertThatThrownBy(() -> service.create(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Income percentage must be between 0 and 100");

        verifyNoInteractions(accountService, goals);
    }

    @Test
    void createValidatesAndPersistsGoalNormalizingFields() {
        when(accountService.ownerOf("ACC-1")).thenReturn(userId);
        when(goals.save(any(MonthlyGoal.class))).thenAnswer(inv -> {
            MonthlyGoal saved = inv.getArgument(0);
            saved.setId(goalId);
            return saved;
        });

        MonthlyGoalResponse response = service.create(new MonthlyGoalRequest("  Reserva  ", "ACC-1",
                GoalMode.FIXED, BigDecimal.valueOf(500), null, BigDecimal.ZERO, "2026-11",
                true, false, false));

        verify(accountService).requireAccess("ACC-1");
        ArgumentCaptor<MonthlyGoal> captor = ArgumentCaptor.forClass(MonthlyGoal.class);
        verify(goals).save(captor.capture());
        MonthlyGoal saved = captor.getValue();
        assertThat(saved.getUserId()).isEqualTo(userId);
        assertThat(saved.getAccountId()).isEqualTo("ACC-1");
        assertThat(saved.getTitle()).isEqualTo("Reserva");
        assertThat(saved.getMode()).isEqualTo(GoalMode.FIXED);
        assertThat(saved.getAmount()).isEqualByComparingTo(BigDecimal.valueOf(500));
        assertThat(saved.getInitialBalance()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(saved.getObjective()).isNull();
        assertThat(saved.getPeriodMonth()).isEqualTo("2026-11");
        assertThat(saved.isActive()).isTrue();
        assertThat(saved.isPaused()).isFalse();
        assertThat(saved.isReserve()).isFalse();
        assertThat(response.id()).isEqualTo(goalId);
        assertThat(response.title()).isEqualTo("Reserva");
        assertThat(response.objective()).isNull();
        verify(goals, never()).findAllByUserIdAndAccountIdAndReserveTrue(any(), any());
    }

    @Test
    void createReserveUnsetsOtherReserveGoals() {
        MonthlyGoal other = goal();
        UUID otherId = UUID.randomUUID();
        other.setId(otherId);
        other.setReserve(true);
        when(accountService.ownerOf("ACC-1")).thenReturn(userId);
        when(goals.findAllByUserIdAndAccountIdAndReserveTrue(userId, "ACC-1"))
                .thenReturn(List.of(other));
        when(goals.save(any(MonthlyGoal.class))).thenAnswer(inv -> inv.getArgument(0));

        MonthlyGoalResponse response = service.create(new MonthlyGoalRequest("Reserva", "ACC-1",
                GoalMode.FIXED, BigDecimal.valueOf(500), BigDecimal.ZERO, null, "2026-11",
                true, false, true));

        assertThat(other.isReserve()).isFalse();
        assertThat(response.reserve()).isTrue();
        ArgumentCaptor<MonthlyGoal> captor = ArgumentCaptor.forClass(MonthlyGoal.class);
        verify(goals).save(captor.capture());
        assertThat(captor.getValue().isReserve()).isTrue();
    }

    @Test
    void updateRejectsAccountChange() {
        MonthlyGoal goal = goal();
        when(goals.findById(goalId)).thenReturn(Optional.of(goal));
        MonthlyGoalRequest request = new MonthlyGoalRequest("Reserva", "OTHER", GoalMode.FIXED,
                BigDecimal.valueOf(500), BigDecimal.ZERO, null, "2026-11", true, false, false);

        assertThatThrownBy(() -> service.update(goalId, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("The account of an investment goal cannot be changed");

        verify(accountService).requireAccess("OTHER");
        verify(accountService).requireAccess(accountId);
        verify(goals, never()).save(any());
    }

    @Test
    void updateRejectsArchivingGoalWithContributedBalance() {
        MonthlyGoal goal = goal();
        when(goals.findById(goalId)).thenReturn(Optional.of(goal));
        when(contributions.sumForGoalAndPeriod(eq(goalId), eq(userId), any(), any()))
                .thenReturn(BigDecimal.valueOf(50));
        MonthlyGoalRequest request = new MonthlyGoalRequest("Reserva", accountId, GoalMode.FIXED,
                BigDecimal.valueOf(500), BigDecimal.ZERO, null, "2026-11", false, false, false);

        assertThatThrownBy(() -> service.update(goalId, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Only investments with zero balance can be archived");

        verify(goals, never()).save(any());
    }

    @Test
    void updateRejectsInitialBalanceChangeAfterContribution() {
        MonthlyGoal goal = goal();
        goal.setInitialBalance(BigDecimal.valueOf(100));
        when(goals.findById(goalId)).thenReturn(Optional.of(goal));
        when(contributions.existsByGoalIdAndUserId(goalId, userId)).thenReturn(true);
        MonthlyGoalRequest request = new MonthlyGoalRequest("Reserva", accountId, GoalMode.FIXED,
                BigDecimal.valueOf(500), BigDecimal.valueOf(250), null, "2026-11", true, false, false);

        assertThatThrownBy(() -> service.update(goalId, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Initial balance can only be changed before any contribution exists");

        verify(goals, never()).save(any());
    }

    @Test
    void updateAllowsUnchangedInitialBalanceAfterContribution() {
        MonthlyGoal goal = goal();
        goal.setInitialBalance(BigDecimal.valueOf(100));
        when(goals.findById(goalId)).thenReturn(Optional.of(goal));
        when(goals.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        MonthlyGoalRequest request = new MonthlyGoalRequest("Reserva", accountId, GoalMode.FIXED,
                BigDecimal.valueOf(500), BigDecimal.valueOf(100), null, "2026-11", true, true, false);

        service.update(goalId, request);

        verify(contributions, never()).existsByGoalIdAndUserId(any(), any());
        verify(goals).save(goal);
    }

    @Test
    void updateReserveUnsetsOtherReserveGoalsAndIgnoresItself() {
        MonthlyGoal goal = goal();
        goal.setReserve(false);
        MonthlyGoal other = goal();
        UUID otherId = UUID.randomUUID();
        other.setId(otherId);
        other.setReserve(true);
        when(goals.findById(goalId)).thenReturn(Optional.of(goal));
        when(goals.findAllByUserIdAndAccountIdAndReserveTrue(userId, accountId))
                .thenReturn(List.of(goal, other));
        when(goals.save(any(MonthlyGoal.class))).thenAnswer(inv -> inv.getArgument(0));

        MonthlyGoalResponse response = service.update(goalId, new MonthlyGoalRequest("  Nova Reserva  ",
                accountId, GoalMode.FIXED, BigDecimal.valueOf(700), BigDecimal.valueOf(10),
                BigDecimal.valueOf(2000), "2026-12", true, true, true));

        assertThat(other.isReserve()).isFalse();
        assertThat(goal.isReserve()).isTrue();
        assertThat(goal.getTitle()).isEqualTo("Nova Reserva");
        assertThat(goal.getAmount()).isEqualByComparingTo(BigDecimal.valueOf(700));
        assertThat(goal.getInitialBalance()).isEqualByComparingTo(BigDecimal.valueOf(10));
        assertThat(goal.getObjective()).isEqualByComparingTo(BigDecimal.valueOf(2000));
        assertThat(goal.getPeriodMonth()).isEqualTo("2026-12");
        assertThat(goal.isPaused()).isTrue();
        assertThat(response.reserve()).isTrue();
        verify(accountService, times(2)).requireAccess(accountId);
    }

    @Test
    void summaryFixedModeComputesValuesAndUsesPeriodWindow() {
        MonthlyGoal goal = goal();
        goal.setInitialBalance(BigDecimal.valueOf(100));
        goal.setObjective(BigDecimal.valueOf(1000));
        when(goals.findById(goalId)).thenReturn(Optional.of(goal));
        when(transactions.sumConfirmedIncome(eq(userId), eq(accountId), any(Date.class), any(Date.class)))
                .thenReturn(BigDecimal.valueOf(1000));
        when(contributions.sumRealizedForGoalAndPeriod(eq(goalId), eq(userId), any(LocalDate.class),
                any(LocalDate.class))).thenReturn(BigDecimal.valueOf(100));
        when(contributions.sumForGoalAndPeriod(eq(goalId), eq(userId), any(LocalDate.class),
                any(LocalDate.class))).thenReturn(BigDecimal.valueOf(200));

        MonthlyGoalSummaryResponse summary = service.summary(goalId, "2026-11");

        ArgumentCaptor<Date> incomeStart = ArgumentCaptor.forClass(Date.class);
        ArgumentCaptor<Date> incomeEnd = ArgumentCaptor.forClass(Date.class);
        verify(transactions).sumConfirmedIncome(eq(userId), eq(accountId),
                incomeStart.capture(), incomeEnd.capture());
        assertThat(incomeStart.getValue()).isEqualTo(
                Date.from(LocalDate.of(2026, 11, 1).atStartOfDay(ZoneOffset.UTC).toInstant()));
        assertThat(incomeEnd.getValue()).isEqualTo(
                Date.from(LocalDate.of(2026, 12, 1).atStartOfDay(ZoneOffset.UTC).toInstant()));
        ArgumentCaptor<LocalDate> realizedStart = ArgumentCaptor.forClass(LocalDate.class);
        ArgumentCaptor<LocalDate> realizedEnd = ArgumentCaptor.forClass(LocalDate.class);
        verify(contributions).sumRealizedForGoalAndPeriod(eq(goalId), eq(userId),
                realizedStart.capture(), realizedEnd.capture());
        assertThat(realizedStart.getValue()).isEqualTo(LocalDate.of(2026, 11, 1));
        assertThat(realizedEnd.getValue()).isEqualTo(LocalDate.of(2026, 12, 1));
        ArgumentCaptor<LocalDate> sumStart = ArgumentCaptor.forClass(LocalDate.class);
        ArgumentCaptor<LocalDate> sumEnd = ArgumentCaptor.forClass(LocalDate.class);
        verify(contributions).sumForGoalAndPeriod(eq(goalId), eq(userId),
                sumStart.capture(), sumEnd.capture());
        assertThat(sumStart.getValue()).isEqualTo(LocalDate.of(2026, 11, 1));
        assertThat(sumEnd.getValue()).isEqualTo(LocalDate.of(2026, 12, 1));

        assertThat(summary.goalId()).isEqualTo(goalId);
        assertThat(summary.accountId()).isEqualTo(accountId);
        assertThat(summary.title()).isEqualTo("Reserva");
        assertThat(summary.periodMonth()).isEqualTo("2026-11");
        assertThat(summary.incomeBase()).isEqualByComparingTo(BigDecimal.valueOf(1000));
        assertThat(summary.expected()).isEqualByComparingTo(BigDecimal.valueOf(500));
        assertThat(summary.realized()).isEqualByComparingTo(BigDecimal.valueOf(100));
        assertThat(summary.difference()).isEqualByComparingTo(BigDecimal.valueOf(400));
        assertThat(summary.progress()).isEqualByComparingTo(BigDecimal.valueOf(20));
        assertThat(summary.initialBalance()).isEqualByComparingTo(BigDecimal.valueOf(100));
        assertThat(summary.objective()).isEqualByComparingTo(BigDecimal.valueOf(1000));
        assertThat(summary.saved()).isEqualByComparingTo(BigDecimal.valueOf(300));
        assertThat(summary.objectiveProgress()).isEqualByComparingTo(BigDecimal.valueOf(30));
    }

    @Test
    void summaryPercentIncomeUsesIncomeBaseAndGoalCreationWindow() {
        MonthlyGoal goal = goal();
        goal.setMode(GoalMode.PERCENT_INCOME);
        goal.setAmount(BigDecimal.valueOf(10));
        goal.setInitialBalance(BigDecimal.valueOf(200));
        goal.setObjective(BigDecimal.valueOf(1000));
        goal.setPeriodMonth("2026-09");
        when(goals.findById(goalId)).thenReturn(Optional.of(goal));
        when(transactions.sumConfirmedIncome(eq(userId), eq(accountId), any(Date.class), any(Date.class)))
                .thenReturn(BigDecimal.valueOf(2500));
        when(contributions.sumRealizedForGoalAndPeriod(eq(goalId), eq(userId), any(LocalDate.class),
                any(LocalDate.class))).thenReturn(BigDecimal.valueOf(125));
        when(contributions.sumForGoalAndPeriod(eq(goalId), eq(userId), any(LocalDate.class),
                any(LocalDate.class))).thenReturn(BigDecimal.valueOf(300));

        MonthlyGoalSummaryResponse summary = service.summary(goalId, "2026-10");

        assertThat(summary.expected()).isEqualByComparingTo(new BigDecimal("250.0000"));
        assertThat(summary.difference()).isEqualByComparingTo(BigDecimal.valueOf(125));
        assertThat(summary.progress()).isEqualByComparingTo(BigDecimal.valueOf(50));
        assertThat(summary.saved()).isEqualByComparingTo(BigDecimal.valueOf(500));
        assertThat(summary.objectiveProgress()).isEqualByComparingTo(BigDecimal.valueOf(50));
        ArgumentCaptor<LocalDate> sumStart = ArgumentCaptor.forClass(LocalDate.class);
        ArgumentCaptor<LocalDate> sumEnd = ArgumentCaptor.forClass(LocalDate.class);
        verify(contributions).sumForGoalAndPeriod(eq(goalId), eq(userId),
                sumStart.capture(), sumEnd.capture());
        assertThat(sumStart.getValue()).isEqualTo(LocalDate.of(2026, 9, 1));
        assertThat(sumEnd.getValue()).isEqualTo(LocalDate.of(2026, 11, 1));
    }

    @Test
    void summaryHandlesNullValuesAndZeroExpected() {
        MonthlyGoal goal = goal();
        goal.setMode(GoalMode.PERCENT_INCOME);
        goal.setAmount(BigDecimal.valueOf(10));
        goal.setInitialBalance(null);
        goal.setObjective(null);
        when(goals.findById(goalId)).thenReturn(Optional.of(goal));
        when(transactions.sumConfirmedIncome(eq(userId), eq(accountId), any(Date.class), any(Date.class)))
                .thenReturn(null);
        when(contributions.sumRealizedForGoalAndPeriod(eq(goalId), eq(userId), any(LocalDate.class),
                any(LocalDate.class))).thenReturn(null);
        when(contributions.sumForGoalAndPeriod(eq(goalId), eq(userId), any(LocalDate.class),
                any(LocalDate.class))).thenReturn(null);

        MonthlyGoalSummaryResponse summary = service.summary(goalId, "2026-11");

        assertThat(summary.incomeBase()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(summary.expected()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(summary.realized()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(summary.difference()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(summary.progress()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(summary.initialBalance()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(summary.objective()).isNull();
        assertThat(summary.saved()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(summary.objectiveProgress()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void contributeRejectsAdjustmentWithTransaction() {
        MonthlyGoal goal = goal();
        UUID txId = UUID.randomUUID();
        when(goals.findById(goalId)).thenReturn(Optional.of(goal));

        assertThatThrownBy(() -> service.contribute(goalId, new GoalContributionRequest(
                BigDecimal.valueOf(75), LocalDate.of(2026, 11, 10), txId, true)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Adjustment contributions cannot link a transaction");

        verify(contributions, never()).existsByTransactionId(any());
        verifyNoInteractions(transactions);
        verify(contributions, never()).save(any());
    }

    @Test
    void contributeRejectsAlreadyLinkedTransaction() {
        MonthlyGoal goal = goal();
        UUID txId = UUID.randomUUID();
        when(goals.findById(goalId)).thenReturn(Optional.of(goal));
        when(contributions.existsByTransactionId(txId)).thenReturn(true);

        assertThatThrownBy(() -> service.contribute(goalId, new GoalContributionRequest(
                BigDecimal.valueOf(75), LocalDate.of(2026, 11, 10), txId, false)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Transaction already linked to a goal contribution");

        verify(transactions, never()).findById(any());
        verify(contributions, never()).save(any());
    }

    @Test
    void contributeRejectsMissingLinkedTransaction() {
        MonthlyGoal goal = goal();
        UUID txId = UUID.randomUUID();
        when(goals.findById(goalId)).thenReturn(Optional.of(goal));
        when(transactions.findById(txId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.contribute(goalId, new GoalContributionRequest(
                BigDecimal.valueOf(75), LocalDate.of(2026, 11, 10), txId, false)))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("Transaction não encontrado: " + txId);

        verify(contributions, never()).save(any());
    }

    @Test
    void contributeRejectsLinkedTransactionFromAnotherAccount() {
        MonthlyGoal goal = goal();
        UUID txId = UUID.randomUUID();
        Transaction transaction = contributionTransaction(txId, "OTHER");
        when(goals.findById(goalId)).thenReturn(Optional.of(goal));
        when(transactions.findById(txId)).thenReturn(Optional.of(transaction));

        assertThatThrownBy(() -> service.contribute(goalId, new GoalContributionRequest(
                BigDecimal.valueOf(75), LocalDate.of(2026, 11, 10), txId, false)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Transaction and goal accounts do not match");

        verify(contributions, never()).save(any());
    }

    @Test
    void contributeRejectsNonNormalLinkedTransaction() {
        MonthlyGoal goal = goal();
        UUID txId = UUID.randomUUID();
        Transaction transaction = contributionTransaction(txId, accountId);
        transaction.setEntryType(TransactionEntryType.CARD);
        when(goals.findById(goalId)).thenReturn(Optional.of(goal));
        when(transactions.findById(txId)).thenReturn(Optional.of(transaction));

        assertThatThrownBy(() -> service.contribute(goalId, new GoalContributionRequest(
                BigDecimal.valueOf(75), LocalDate.of(2026, 11, 10), txId, false)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Only normal transactions can be linked to a goal contribution");

        verify(contributions, never()).save(any());
    }

    @Test
    void contributeRejectsMismatchedLinkedTransactionFields() {
        MonthlyGoal goal = goal();
        UUID txId = UUID.randomUUID();
        Transaction transaction = contributionTransaction(txId, accountId);
        when(goals.findById(goalId)).thenReturn(Optional.of(goal));
        when(transactions.findById(txId)).thenReturn(Optional.of(transaction));
        GoalContributionRequest request = new GoalContributionRequest(
                BigDecimal.valueOf(75), LocalDate.of(2026, 11, 10), txId, false);

        transaction.setIncome(true);
        assertThatThrownBy(() -> service.contribute(goalId, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Linked contribution must match a confirmed expense transaction");

        transaction.setIncome(false);
        transaction.setStatus(TransactionStatus.PENDING);
        assertThatThrownBy(() -> service.contribute(goalId, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Linked contribution must match a confirmed expense transaction");

        transaction.setStatus(TransactionStatus.OK);
        transaction.setValue(BigDecimal.valueOf(80));
        assertThatThrownBy(() -> service.contribute(goalId, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Linked contribution must match a confirmed expense transaction");

        transaction.setValue(BigDecimal.valueOf(75));
        transaction.setExecutionDate(Date.from(LocalDate.of(2026, 11, 11)
                .atTime(12, 0).toInstant(ZoneOffset.UTC)));
        assertThatThrownBy(() -> service.contribute(goalId, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Linked contribution must match a confirmed expense transaction");

        verify(contributions, never()).save(any());
        verify(transactions, never()).save(any());
    }

    @Test
    void contributeLinksConfirmedNormalExpenseTransaction() {
        MonthlyGoal goal = goal();
        UUID txId = UUID.randomUUID();
        Transaction transaction = contributionTransaction(txId, accountId);
        when(goals.findById(goalId)).thenReturn(Optional.of(goal));
        when(transactions.findById(txId)).thenReturn(Optional.of(transaction));

        service.contribute(goalId, new GoalContributionRequest(
                BigDecimal.valueOf(75), LocalDate.of(2026, 11, 10), txId, null));

        ArgumentCaptor<GoalContribution> captor = ArgumentCaptor.forClass(GoalContribution.class);
        verify(contributions).save(captor.capture());
        GoalContribution saved = captor.getValue();
        assertThat(saved.getUserId()).isEqualTo(userId);
        assertThat(saved.getGoal()).isSameAs(goal);
        assertThat(saved.getAmount()).isEqualByComparingTo(BigDecimal.valueOf(75));
        assertThat(saved.getDate()).isEqualTo(LocalDate.of(2026, 11, 10));
        assertThat(saved.getTransactionId()).isEqualTo(txId);
        assertThat(saved.isAdjustment()).isFalse();
        assertThat(saved.isAutoCreated()).isFalse();
        verify(transactions, never()).save(any());
        verifyNoInteractions(categories);
    }

    @Test
    void contributeAutoCreatesInvestmentTransaction() {
        MonthlyGoal goal = goal();
        Category investment = new Category();
        investment.setId(UUID.randomUUID());
        investment.setTitle("Investimentos");
        UUID generatedId = UUID.randomUUID();
        when(goals.findById(goalId)).thenReturn(Optional.of(goal));
        when(categories.ensureInvestmentCategory(userId)).thenReturn(investment);
        when(transactions.save(any(Transaction.class))).thenAnswer(inv -> {
            Transaction saved = inv.getArgument(0);
            saved.setId(generatedId);
            return saved;
        });

        service.contribute(goalId, new GoalContributionRequest(
                BigDecimal.valueOf(75), LocalDate.of(2026, 11, 10), null, null));

        ArgumentCaptor<Transaction> txCaptor = ArgumentCaptor.forClass(Transaction.class);
        verify(transactions).save(txCaptor.capture());
        Transaction tx = txCaptor.getValue();
        assertThat(tx.getUserId()).isEqualTo(userId);
        assertThat(tx.getAccountId()).isEqualTo(accountId);
        assertThat(tx.getTitle()).isEqualTo("Aporte: Reserva");
        assertThat(tx.getValue()).isEqualByComparingTo(BigDecimal.valueOf(75));
        assertThat(tx.isIncome()).isFalse();
        assertThat(tx.getCategory()).isSameAs(investment);
        assertThat(tx.getExecutionDate()).isEqualTo(
                Date.from(LocalDate.of(2026, 11, 10).atTime(12, 0).toInstant(ZoneOffset.UTC)));
        assertThat(tx.getStatus()).isEqualTo(TransactionStatus.OK);
        assertThat(tx.getEntryType()).isEqualTo(TransactionEntryType.NORMAL);

        ArgumentCaptor<GoalContribution> captor = ArgumentCaptor.forClass(GoalContribution.class);
        verify(contributions).save(captor.capture());
        GoalContribution saved = captor.getValue();
        assertThat(saved.getTransactionId()).isEqualTo(generatedId);
        assertThat(saved.isAutoCreated()).isTrue();
        assertThat(saved.isAdjustment()).isFalse();
        assertThat(saved.getAmount()).isEqualByComparingTo(BigDecimal.valueOf(75));
        assertThat(saved.getDate()).isEqualTo(LocalDate.of(2026, 11, 10));
    }

    @Test
    void removeContributionDeletesGeneratedTransaction() {
        MonthlyGoal goal = goal();
        UUID contributionId = UUID.randomUUID();
        UUID txId = UUID.randomUUID();
        GoalContribution contribution = new GoalContribution();
        contribution.setId(contributionId);
        contribution.setGoal(goal);
        contribution.setAutoCreated(true);
        contribution.setTransactionId(txId);
        Transaction transaction = new Transaction();
        transaction.setId(txId);
        when(contributions.findById(contributionId)).thenReturn(Optional.of(contribution));
        when(transactions.findById(txId)).thenReturn(Optional.of(transaction));

        service.removeContribution(contributionId);

        verify(accountService).requireAccess(accountId);
        verify(transactions).delete(transaction);
        verify(contributions).delete(contribution);
    }

    @Test
    void removeContributionKeepsLinkedTransaction() {
        MonthlyGoal goal = goal();
        UUID contributionId = UUID.randomUUID();
        GoalContribution contribution = new GoalContribution();
        contribution.setId(contributionId);
        contribution.setGoal(goal);
        contribution.setAutoCreated(false);
        contribution.setTransactionId(UUID.randomUUID());
        when(contributions.findById(contributionId)).thenReturn(Optional.of(contribution));

        service.removeContribution(contributionId);

        verify(accountService).requireAccess(accountId);
        verify(contributions).delete(contribution);
        verifyNoInteractions(transactions);
    }

    @Test
    void removeContributionWithoutTransactionDoesNotTouchTransactions() {
        MonthlyGoal goal = goal();
        UUID contributionId = UUID.randomUUID();
        GoalContribution contribution = new GoalContribution();
        contribution.setId(contributionId);
        contribution.setGoal(goal);
        contribution.setAutoCreated(true);
        contribution.setTransactionId(null);
        when(contributions.findById(contributionId)).thenReturn(Optional.of(contribution));

        service.removeContribution(contributionId);

        verify(contributions).delete(contribution);
        verifyNoInteractions(transactions);
    }

    @Test
    void removeContributionRejectsMissingContribution() {
        UUID contributionId = UUID.randomUUID();
        when(contributions.findById(contributionId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.removeContribution(contributionId))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("GoalContribution não encontrado: " + contributionId);

        verifyNoInteractions(accountService, transactions);
        verify(contributions, never()).delete(any());
    }

    @Test
    void deleteRemovesGeneratedTransactionsOfContributions() {
        MonthlyGoal goal = goal();
        UUID generatedTxId = UUID.randomUUID();
        Transaction generated = new Transaction();
        generated.setId(generatedTxId);
        GoalContribution auto = new GoalContribution();
        auto.setAutoCreated(true);
        auto.setTransactionId(generatedTxId);
        GoalContribution linked = new GoalContribution();
        linked.setAutoCreated(false);
        linked.setTransactionId(UUID.randomUUID());
        when(goals.findById(goalId)).thenReturn(Optional.of(goal));
        when(contributions.sumForGoalAndPeriod(eq(goalId), eq(userId), any(), any()))
                .thenReturn(BigDecimal.ZERO);
        when(contributions.findAllByGoalIdAndUserId(goalId, userId)).thenReturn(List.of(auto, linked));
        when(transactions.findById(generatedTxId)).thenReturn(Optional.of(generated));

        service.delete(goalId);

        verify(transactions).delete(generated);
        verify(transactions, times(1)).findById(any());
        verify(contributions).deleteAllByGoalIdAndUserId(goalId, userId);
        verify(goals).delete(goal);
    }

    @Test
    void deleteRejectsMissingGoal() {
        when(goals.findById(goalId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.delete(goalId))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("MonthlyGoal não encontrado: " + goalId);

        verifyNoInteractions(accountService, contributions);
        verify(goals, never()).delete(any());
    }

    @Test
    void deleteRejectsGoalWithContributedBalance() {
        MonthlyGoal goal = goal();
        when(goals.findById(goalId)).thenReturn(Optional.of(goal));
        when(contributions.sumForGoalAndPeriod(eq(goalId), eq(userId), any(), any()))
                .thenReturn(BigDecimal.TEN);

        assertThatThrownBy(() -> service.delete(goalId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Only investments with zero balance can be deleted");

        verify(contributions, never()).deleteAllByGoalIdAndUserId(any(), any());
        verify(goals, never()).delete(any());
    }

    private Transaction contributionTransaction(UUID id, String account) {
        Transaction transaction = new Transaction();
        transaction.setId(id);
        transaction.setAccountId(account);
        transaction.setEntryType(TransactionEntryType.NORMAL);
        transaction.setStatus(TransactionStatus.OK);
        transaction.setIncome(false);
        transaction.setValue(BigDecimal.valueOf(75));
        transaction.setExecutionDate(Date.from(LocalDate.of(2026, 11, 10)
                .atTime(12, 0).toInstant(ZoneOffset.UTC)));
        return transaction;
    }

    private MonthlyGoalRequest request(boolean active, boolean paused) {
        return new MonthlyGoalRequest("Reserva", accountId, GoalMode.FIXED, BigDecimal.valueOf(500),
                BigDecimal.ZERO, null, "2026-11", active, paused, false);
    }

    private MonthlyGoal goal() {
        MonthlyGoal goal = new MonthlyGoal();
        goal.setId(goalId);
        goal.setUserId(userId);
        goal.setAccountId(accountId);
        goal.setTitle("Reserva");
        goal.setMode(GoalMode.FIXED);
        goal.setAmount(BigDecimal.valueOf(500));
        goal.setPeriodMonth("2026-11");
        return goal;
    }
}
