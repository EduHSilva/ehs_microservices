package com.silva.edu.finances.services;

import com.silva.edu.finances.domain.DashboardHorizon;
import com.silva.edu.finances.domain.dtos.response.AssistantSnapshotResponse;
import com.silva.edu.finances.domain.dtos.response.AssistantTransactionsResponse;
import com.silva.edu.finances.domain.dtos.response.CreditCardResponse;
import com.silva.edu.finances.domain.dtos.response.DashboardPendingResponse;
import com.silva.edu.finances.domain.dtos.response.DashboardReportResponse;
import com.silva.edu.finances.domain.dtos.response.DashboardSummaryResponse;
import com.silva.edu.finances.domain.dtos.response.FinanceAccountResponse;
import com.silva.edu.finances.domain.dtos.response.MonthlyGoalResponse;
import com.silva.edu.finances.domain.dtos.response.MonthlyGoalSummaryResponse;
import com.silva.edu.finances.domain.entities.Category;
import com.silva.edu.finances.domain.entities.CreditCard;
import com.silva.edu.finances.domain.entities.Transaction;
import com.silva.edu.finances.domain.enums.FinancialAccountType;
import com.silva.edu.finances.domain.enums.GoalMode;
import com.silva.edu.finances.domain.enums.TransactionEntryType;
import com.silva.edu.finances.domain.enums.TransactionStatus;
import com.silva.edu.finances.repositories.TransactionRepository;
import com.silva.edu.finances.services.impl.CreditCardInvoiceCalculator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AssistantContextServiceTest {

    @Mock
    private FinanceAccountService accounts;

    @Mock
    private DashboardService dashboard;

    @Mock
    private MonthlyGoalService goals;

    @Mock
    private CreditCardService cards;

    @Mock
    private TransactionRepository transactions;

    private AssistantContextService service;

    private final String accountId = "ACC-1";
    private final LocalDate today = LocalDate.now(ZoneOffset.UTC);

    @BeforeEach
    void setUp() {
        service = new AssistantContextService(accounts, dashboard, goals, cards, transactions);
    }

    private Category category(String title) {
        Category category = new Category();
        category.setId(UUID.randomUUID());
        category.setTitle(title);
        return category;
    }

    private CreditCard card(String name) {
        CreditCard card = new CreditCard();
        card.setId(UUID.randomUUID());
        card.setName(name);
        return card;
    }

    private Transaction transaction(String title, String value, boolean income, TransactionStatus status,
                                    TransactionEntryType type, Category category, CreditCard card, LocalDate date) {
        Transaction transaction = new Transaction();
        transaction.setId(UUID.randomUUID());
        transaction.setAccountId(accountId);
        transaction.setTitle(title);
        transaction.setValue(value == null ? null : new BigDecimal(value));
        transaction.setIncome(income);
        transaction.setStatus(status);
        transaction.setEntryType(type);
        transaction.setCategory(category);
        transaction.setCreditCard(card);
        transaction.setExecutionDate(date == null ? null
                : Date.from(date.atTime(12, 0).toInstant(ZoneOffset.UTC)));
        return transaction;
    }

    private DashboardSummaryResponse minimalSummary(int horizon) {
        return new DashboardSummaryResponse(accountId, horizon, Instant.now(), null, null, null, null, null, null);
    }

    private DashboardReportResponse minimalReports() {
        return new DashboardReportResponse(accountId, 3, Instant.now(), null, null, null, null, null);
    }

    private DashboardPendingResponse minimalPending() {
        return new DashboardPendingResponse(accountId, 15, null);
    }

    @Test
    void transactionsRejectsMissingOrInvalidPeriods() {
        assertThatThrownBy(() -> service.transactions(accountId, null, today, null, 10))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("from and to are required");
        assertThatThrownBy(() -> service.transactions(accountId, today, null, null, 10))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("from and to are required");
        assertThatThrownBy(() -> service.transactions(accountId, today, today.minusDays(1), null, 10))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("to must not be before from");
        assertThatThrownBy(() -> service.transactions(accountId, today, today.plusDays(367), null, 10))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Period is too long (max 366 days)");

        verify(accounts, times(4)).requireAccess(accountId);
        verifyNoInteractions(transactions);
    }

    @Test
    void transactionsAllowsMaximumWindowAndEmptyResult() {
        LocalDate from = today;
        LocalDate to = today.plusDays(366);
        when(transactions.findAllByAccountIdAndExecutionDateBetween(eq(accountId), any(Date.class), any(Date.class),
                any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));

        AssistantTransactionsResponse result = service.transactions(accountId, from, to, null, 10);

        assertThat(result.accountId()).isEqualTo(accountId);
        assertThat(result.from()).isEqualTo(from);
        assertThat(result.to()).isEqualTo(to);
        assertThat(result.income()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(result.expenses()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(result.net()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(result.count()).isZero();
        assertThat(result.items()).isEmpty();

        ArgumentCaptor<Date> startCaptor = ArgumentCaptor.forClass(Date.class);
        ArgumentCaptor<Date> endCaptor = ArgumentCaptor.forClass(Date.class);
        verify(transactions).findAllByAccountIdAndExecutionDateBetween(eq(accountId), startCaptor.capture(),
                endCaptor.capture(), any(Pageable.class));
        assertThat(startCaptor.getValue()).isEqualTo(CreditCardInvoiceCalculator.toDate(from));
        assertThat(endCaptor.getValue()).isEqualTo(Date.from(
                to.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().minusMillis(1)));
    }

    @Test
    void transactionsComputesConfirmedCompetenceTotalsAndCapsItems() {
        LocalDate from = LocalDate.of(2026, 11, 1);
        LocalDate to = LocalDate.of(2026, 11, 10);
        CreditCard card = card("Cartão");
        List<Transaction> fetched = List.of(
                transaction("Salário", "300", true, TransactionStatus.OK, TransactionEntryType.NORMAL,
                        category("Salário"), null, from),
                transaction("Freela", "50", true, TransactionStatus.OK, TransactionEntryType.CARD,
                        category("Salário"), card, from.plusDays(1)),
                transaction("Mercado", "120", false, TransactionStatus.OK, TransactionEntryType.NORMAL,
                        category("Alimentação"), null, from.plusDays(2)),
                transaction("Cinema", "80", false, TransactionStatus.OK, TransactionEntryType.CARD,
                        category("Lazer"), card, from.plusDays(3)),
                transaction("Pendente", "40", false, TransactionStatus.PENDING, TransactionEntryType.NORMAL,
                        category("Lazer"), null, from.plusDays(4)),
                transaction("Transferência", "25", false, TransactionStatus.OK, TransactionEntryType.TRANSFER,
                        null, null, from.plusDays(5)),
                transaction("Pagamento fatura", "15", false, TransactionStatus.OK,
                        TransactionEntryType.INVOICE_PAYMENT, null, null, from.plusDays(6)),
                transaction("Sem valor", null, false, TransactionStatus.OK, TransactionEntryType.NORMAL,
                        null, null, from.plusDays(7)));
        when(transactions.findAllByAccountIdAndExecutionDateBetween(eq(accountId), any(Date.class), any(Date.class),
                any(Pageable.class))).thenReturn(new PageImpl<>(fetched));

        AssistantTransactionsResponse result = service.transactions(accountId, from, to, null, 5);

        assertThat(result.accountId()).isEqualTo(accountId);
        assertThat(result.from()).isEqualTo(from);
        assertThat(result.to()).isEqualTo(to);
        assertThat(result.income()).isEqualByComparingTo(BigDecimal.valueOf(350));
        assertThat(result.expenses()).isEqualByComparingTo(BigDecimal.valueOf(200));
        assertThat(result.net()).isEqualByComparingTo(BigDecimal.valueOf(150));
        assertThat(result.count()).isEqualTo(8);
        assertThat(result.items()).hasSize(5);

        AssistantSnapshotResponse.TransactionLine salary = result.items().get(0);
        assertThat(salary.date()).isEqualTo(from);
        assertThat(salary.title()).isEqualTo("Salário");
        assertThat(salary.amount()).isEqualByComparingTo(BigDecimal.valueOf(300));
        assertThat(salary.income()).isTrue();
        assertThat(salary.category()).isEqualTo("Salário");
        assertThat(salary.status()).isEqualTo("OK");
        assertThat(salary.entryType()).isEqualTo("NORMAL");
        assertThat(salary.card()).isNull();

        AssistantSnapshotResponse.TransactionLine freelance = result.items().get(1);
        assertThat(freelance.date()).isEqualTo(from.plusDays(1));
        assertThat(freelance.title()).isEqualTo("Freela");
        assertThat(freelance.amount()).isEqualByComparingTo(BigDecimal.valueOf(50));
        assertThat(freelance.income()).isTrue();
        assertThat(freelance.entryType()).isEqualTo("CARD");
        assertThat(freelance.card()).isEqualTo("Cartão");

        AssistantSnapshotResponse.TransactionLine pending = result.items().get(4);
        assertThat(pending.title()).isEqualTo("Pendente");
        assertThat(pending.status()).isEqualTo("PENDING");
        assertThat(pending.income()).isFalse();

        assertThat(service.transactions(accountId, from, to, null, 0).items()).hasSize(1);
        assertThat(service.transactions(accountId, from, to, null, 500).items()).hasSize(8);

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        ArgumentCaptor<Date> startCaptor = ArgumentCaptor.forClass(Date.class);
        ArgumentCaptor<Date> endCaptor = ArgumentCaptor.forClass(Date.class);
        verify(transactions, times(3)).findAllByAccountIdAndExecutionDateBetween(eq(accountId),
                startCaptor.capture(), endCaptor.capture(), pageableCaptor.capture());
        for (Pageable pageable : pageableCaptor.getAllValues()) {
            assertThat(pageable.getPageNumber()).isZero();
            assertThat(pageable.getPageSize()).isEqualTo(500);
            Sort.Order order = pageable.getSort().getOrderFor("executionDate");
            assertThat(order).isNotNull();
            assertThat(order.getDirection()).isEqualTo(Sort.Direction.DESC);
        }
        for (Date start : startCaptor.getAllValues()) {
            assertThat(start).isEqualTo(CreditCardInvoiceCalculator.toDate(from));
        }
        Date expectedEnd = Date.from(to.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().minusMillis(1));
        for (Date end : endCaptor.getAllValues()) {
            assertThat(end).isEqualTo(expectedEnd);
        }
    }

    @Test
    void transactionsFiltersByCategoryInCaseInsensitiveContains() {
        LocalDate from = LocalDate.of(2026, 11, 1);
        LocalDate to = LocalDate.of(2026, 11, 30);
        List<Transaction> fetched = List.of(
                transaction("Mercado", "100", false, TransactionStatus.OK, TransactionEntryType.NORMAL,
                        category("Alimentação"), null, from),
                transaction("Restaurante", "50", false, TransactionStatus.OK, TransactionEntryType.NORMAL,
                        category("Alimentação fora"), null, from),
                transaction("Cinema", "30", false, TransactionStatus.OK, TransactionEntryType.NORMAL,
                        category("Lazer"), null, from),
                transaction("Sem categoria", "20", false, TransactionStatus.OK, TransactionEntryType.NORMAL,
                        null, null, from),
                transaction("Bônus", "200", true, TransactionStatus.OK, TransactionEntryType.NORMAL,
                        category("Alimentação"), null, from));
        when(transactions.findAllByAccountIdAndExecutionDateBetween(eq(accountId), any(Date.class), any(Date.class),
                any(Pageable.class))).thenReturn(new PageImpl<>(fetched));

        AssistantTransactionsResponse filtered = service.transactions(accountId, from, to, "  ALI  ", 10);

        assertThat(filtered.count()).isEqualTo(3);
        assertThat(filtered.income()).isEqualByComparingTo(BigDecimal.valueOf(200));
        assertThat(filtered.expenses()).isEqualByComparingTo(BigDecimal.valueOf(150));
        assertThat(filtered.net()).isEqualByComparingTo(BigDecimal.valueOf(50));
        assertThat(filtered.items()).extracting(AssistantSnapshotResponse.TransactionLine::title)
                .containsExactly("Mercado", "Restaurante", "Bônus");
        assertThat(filtered.items().get(0).category()).isEqualTo("Alimentação");

        AssistantTransactionsResponse blank = service.transactions(accountId, from, to, "   ", 10);

        assertThat(blank.count()).isEqualTo(5);
        assertThat(blank.items()).hasSize(5);
        assertThat(blank.income()).isEqualByComparingTo(BigDecimal.valueOf(200));
        assertThat(blank.expenses()).isEqualByComparingTo(BigDecimal.valueOf(200));
        assertThat(blank.net()).isEqualByComparingTo(BigDecimal.ZERO);
        verify(accounts, times(2)).requireAccess(accountId);
    }

    @Test
    void reportsDelegatesAfterRequireAccess() {
        DashboardReportResponse report = minimalReports();
        when(dashboard.reports(accountId, 6)).thenReturn(report);

        DashboardReportResponse result = service.reports(accountId, 6);

        assertThat(result).isSameAs(report);
        InOrder order = inOrder(accounts, dashboard);
        order.verify(accounts).requireAccess(accountId);
        order.verify(dashboard).reports(accountId, 6);
    }

    @Test
    void snapshotBuildsFullContextForCurrentMonth() {
        YearMonth current = YearMonth.from(today);
        int expectedHorizon = Math.max(1,
                Math.min(DashboardHorizon.daysUntilEndOfMonth(current.toString(), today), 45));
        when(accounts.get(accountId)).thenReturn(new FinanceAccountResponse(accountId, "Conta",
                FinancialAccountType.PF, BigDecimal.ZERO, BigDecimal.valueOf(100), "BRL", "OWNER"));

        DashboardSummaryResponse.Cash cash = new DashboardSummaryResponse.Cash(BigDecimal.valueOf(100),
                BigDecimal.valueOf(1000), BigDecimal.valueOf(400), BigDecimal.valueOf(600), BigDecimal.valueOf(700));
        DashboardSummaryResponse.Investments investments = new DashboardSummaryResponse.Investments(
                BigDecimal.valueOf(500), BigDecimal.valueOf(100), BigDecimal.valueOf(20), BigDecimal.valueOf(80),
                BigDecimal.valueOf(580));
        DashboardSummaryResponse.NetWorth netWorth = new DashboardSummaryResponse.NetWorth(
                BigDecimal.valueOf(600), BigDecimal.valueOf(1280));
        DashboardSummaryResponse.LivingCost livingCost = new DashboardSummaryResponse.LivingCost(
                BigDecimal.valueOf(1500), 6, BigDecimal.valueOf(9000),
                new DashboardSummaryResponse.Reserve("goal-1", "Reserva", BigDecimal.valueOf(3000),
                        BigDecimal.valueOf(2)));
        List<DashboardSummaryResponse.CategoryShare> shares = List.of(new DashboardSummaryResponse.CategoryShare(
                "cat-1", "Alimentação", "#f00", BigDecimal.valueOf(400), BigDecimal.valueOf(40)));
        DashboardSummaryResponse summary = new DashboardSummaryResponse(accountId, expectedHorizon, Instant.now(),
                cash, investments, netWorth, livingCost, shares, null);
        when(dashboard.summary(accountId, expectedHorizon)).thenReturn(summary);

        DashboardReportResponse.Totals totals = new DashboardReportResponse.Totals(BigDecimal.valueOf(3000),
                BigDecimal.valueOf(1500), BigDecimal.valueOf(1500), BigDecimal.valueOf(50.0),
                BigDecimal.valueOf(1000), BigDecimal.valueOf(500), BigDecimal.valueOf(200));
        List<DashboardReportResponse.MonthFlow> monthly = List.of(new DashboardReportResponse.MonthFlow(
                current.toString(), BigDecimal.valueOf(1000), BigDecimal.valueOf(500), BigDecimal.valueOf(500),
                BigDecimal.valueOf(300), BigDecimal.valueOf(200), BigDecimal.valueOf(50)));
        DashboardReportResponse reports = new DashboardReportResponse(accountId, 3, Instant.now(), "2026-09",
                "2026-11", totals, monthly, List.of());
        when(dashboard.reports(accountId, 3)).thenReturn(reports);

        UUID pendingId = UUID.randomUUID();
        DashboardPendingResponse pending = new DashboardPendingResponse(accountId, 15,
                List.of(new DashboardPendingResponse.Item(pendingId, "RECURRENCE", "Aluguel",
                        BigDecimal.valueOf(500), false, today.plusDays(3), "PENDING")));
        when(dashboard.pending(accountId, 15)).thenReturn(pending);

        UUID goalId = UUID.randomUUID();
        UUID goalNoPeriod = UUID.randomUUID();
        UUID goalNullSummary = UUID.randomUUID();
        UUID goalPaused = UUID.randomUUID();
        UUID goalInactive = UUID.randomUUID();
        List<MonthlyGoalResponse> goalList = List.of(
                new MonthlyGoalResponse(goalId, accountId, "Meta", GoalMode.FIXED, BigDecimal.TEN, BigDecimal.ZERO,
                        BigDecimal.valueOf(1000), current.toString(), true, false, false),
                new MonthlyGoalResponse(goalNoPeriod, accountId, "Sem período", GoalMode.FIXED, BigDecimal.TEN,
                        BigDecimal.ZERO, null, current.toString(), true, false, false),
                new MonthlyGoalResponse(goalNullSummary, accountId, "Nula", GoalMode.FIXED, BigDecimal.TEN,
                        BigDecimal.ZERO, null, current.toString(), true, false, false),
                new MonthlyGoalResponse(goalPaused, accountId, "Pausada", GoalMode.FIXED, BigDecimal.TEN,
                        BigDecimal.ZERO, null, current.toString(), true, true, false),
                new MonthlyGoalResponse(goalInactive, accountId, "Inativa", GoalMode.FIXED, BigDecimal.TEN,
                        BigDecimal.ZERO, null, current.toString(), false, false, false),
                new MonthlyGoalResponse(null, accountId, "Sem id", GoalMode.FIXED, BigDecimal.TEN,
                        BigDecimal.ZERO, null, current.toString(), true, false, false));
        when(goals.list(accountId, 0, 10)).thenReturn(new PageImpl<>(goalList));
        MonthlyGoalSummaryResponse goalSummary = new MonthlyGoalSummaryResponse(goalId, accountId, "Meta",
                current.toString(), BigDecimal.valueOf(3000), BigDecimal.valueOf(30), BigDecimal.valueOf(31),
                BigDecimal.valueOf(1), BigDecimal.valueOf(103.3), BigDecimal.ZERO, BigDecimal.valueOf(1000),
                BigDecimal.valueOf(500), BigDecimal.valueOf(50.0));
        when(goals.summary(goalId, current.toString())).thenReturn(goalSummary);
        when(goals.summary(goalNoPeriod, current.toString()))
                .thenThrow(new IllegalArgumentException("fora do mês"));
        when(goals.summary(goalNullSummary, current.toString())).thenReturn(null);

        UUID cardId = UUID.randomUUID();
        when(cards.list(accountId)).thenReturn(List.of(new CreditCardResponse(cardId, accountId, "Cartão",
                BigDecimal.valueOf(2000), 10, 20, "ACTIVE", BigDecimal.valueOf(300))));

        Transaction periodTransaction = transaction("Salário", "1000", true, TransactionStatus.OK,
                TransactionEntryType.NORMAL, null, null, current.atDay(5));
        when(transactions.findAllByAccountIdAndExecutionDateBetween(eq(accountId), any(Date.class), any(Date.class),
                any(Pageable.class))).thenReturn(new PageImpl<>(List.of(periodTransaction)));

        AssistantSnapshotResponse response = service.snapshot(accountId, null);

        assertThat(response.generatedAt()).isNotNull();
        assertThat(response.month()).isEqualTo(current.toString());
        assertThat(response.account().id()).isEqualTo(accountId);
        assertThat(response.account().name()).isEqualTo("Conta");
        assertThat(response.account().type()).isEqualTo("PF");
        assertThat(response.account().currency()).isEqualTo("BRL");
        assertThat(response.account().role()).isEqualTo("OWNER");
        assertThat(response.account().balance()).isEqualByComparingTo(BigDecimal.valueOf(100));

        assertThat(response.cash().currentBalance()).isEqualByComparingTo(BigDecimal.valueOf(100));
        assertThat(response.cash().monthIncome()).isEqualByComparingTo(BigDecimal.valueOf(1000));
        assertThat(response.cash().monthExpenses()).isEqualByComparingTo(BigDecimal.valueOf(400));
        assertThat(response.cash().monthNet()).isEqualByComparingTo(BigDecimal.valueOf(600));
        assertThat(response.cash().projectedClosingBalance()).isEqualByComparingTo(BigDecimal.valueOf(700));

        assertThat(response.investments().total()).isEqualByComparingTo(BigDecimal.valueOf(500));
        assertThat(response.investments().monthContributions()).isEqualByComparingTo(BigDecimal.valueOf(100));
        assertThat(response.investments().monthWithdrawals()).isEqualByComparingTo(BigDecimal.valueOf(20));
        assertThat(response.investments().monthNet()).isEqualByComparingTo(BigDecimal.valueOf(80));
        assertThat(response.investments().projectedClosingBalance()).isEqualByComparingTo(BigDecimal.valueOf(580));

        assertThat(response.netWorth().current()).isEqualByComparingTo(BigDecimal.valueOf(600));
        assertThat(response.netWorth().projected()).isEqualByComparingTo(BigDecimal.valueOf(1280));
        assertThat(response.livingCost().monthlyAverage()).isEqualByComparingTo(BigDecimal.valueOf(1500));
        assertThat(response.livingCost().months()).isEqualTo(6);
        assertThat(response.livingCost().total()).isEqualByComparingTo(BigDecimal.valueOf(9000));

        assertThat(response.topCategories()).hasSize(1);
        assertThat(response.topCategories().get(0).title()).isEqualTo("Alimentação");
        assertThat(response.topCategories().get(0).amount()).isEqualByComparingTo(BigDecimal.valueOf(400));
        assertThat(response.topCategories().get(0).share()).isEqualByComparingTo(BigDecimal.valueOf(40));

        assertThat(response.pending()).hasSize(1);
        AssistantSnapshotResponse.PendingItem pendingItem = response.pending().get(0);
        assertThat(pendingItem.kind()).isEqualTo("RECURRENCE");
        assertThat(pendingItem.title()).isEqualTo("Aluguel");
        assertThat(pendingItem.amount()).isEqualByComparingTo(BigDecimal.valueOf(500));
        assertThat(pendingItem.income()).isFalse();
        assertThat(pendingItem.date()).isEqualTo(today.plusDays(3));
        assertThat(pendingItem.status()).isEqualTo("PENDING");

        assertThat(response.monthly()).hasSize(1);
        AssistantSnapshotResponse.MonthFlow monthFlow = response.monthly().get(0);
        assertThat(monthFlow.month()).isEqualTo(current.toString());
        assertThat(monthFlow.income()).isEqualByComparingTo(BigDecimal.valueOf(1000));
        assertThat(monthFlow.expenses()).isEqualByComparingTo(BigDecimal.valueOf(500));
        assertThat(monthFlow.net()).isEqualByComparingTo(BigDecimal.valueOf(500));
        assertThat(monthFlow.essential()).isEqualByComparingTo(BigDecimal.valueOf(300));
        assertThat(monthFlow.recreation()).isEqualByComparingTo(BigDecimal.valueOf(200));
        assertThat(monthFlow.investments()).isEqualByComparingTo(BigDecimal.valueOf(50));

        assertThat(response.totals().income()).isEqualByComparingTo(BigDecimal.valueOf(3000));
        assertThat(response.totals().expenses()).isEqualByComparingTo(BigDecimal.valueOf(1500));
        assertThat(response.totals().net()).isEqualByComparingTo(BigDecimal.valueOf(1500));
        assertThat(response.totals().savingsRate()).isEqualByComparingTo(BigDecimal.valueOf(50.0));
        assertThat(response.totals().investments()).isEqualByComparingTo(BigDecimal.valueOf(200));

        assertThat(response.goals()).hasSize(1);
        AssistantSnapshotResponse.GoalSummary goal = response.goals().get(0);
        assertThat(goal.title()).isEqualTo("Meta");
        assertThat(goal.periodMonth()).isEqualTo(current.toString());
        assertThat(goal.expected()).isEqualByComparingTo(BigDecimal.valueOf(30));
        assertThat(goal.realized()).isEqualByComparingTo(BigDecimal.valueOf(31));
        assertThat(goal.progress()).isEqualByComparingTo(BigDecimal.valueOf(103.3));
        assertThat(goal.objective()).isEqualByComparingTo(BigDecimal.valueOf(1000));
        assertThat(goal.saved()).isEqualByComparingTo(BigDecimal.valueOf(500));
        assertThat(goal.objectiveProgress()).isEqualByComparingTo(BigDecimal.valueOf(50.0));

        assertThat(response.cards()).hasSize(1);
        AssistantSnapshotResponse.Card card = response.cards().get(0);
        assertThat(card.name()).isEqualTo("Cartão");
        assertThat(card.cardLimit()).isEqualByComparingTo(BigDecimal.valueOf(2000));
        assertThat(card.openInvoiceTotal()).isEqualByComparingTo(BigDecimal.valueOf(300));
        assertThat(card.closingDay()).isEqualTo(10);
        assertThat(card.dueDay()).isEqualTo(20);
        assertThat(card.status()).isEqualTo("ACTIVE");

        assertThat(response.transactions()).hasSize(1);
        AssistantSnapshotResponse.TransactionLine line = response.transactions().get(0);
        assertThat(line.date()).isEqualTo(current.atDay(5));
        assertThat(line.title()).isEqualTo("Salário");
        assertThat(line.amount()).isEqualByComparingTo(BigDecimal.valueOf(1000));
        assertThat(line.income()).isTrue();
        assertThat(line.category()).isNull();
        assertThat(line.status()).isEqualTo("OK");
        assertThat(line.entryType()).isEqualTo("NORMAL");
        assertThat(line.card()).isNull();

        verify(accounts).requireAccess(accountId);
        verify(accounts).get(accountId);
        verify(dashboard).summary(accountId, expectedHorizon);
        verify(dashboard).reports(accountId, 3);
        verify(dashboard).pending(accountId, 15);
        verify(goals).list(accountId, 0, 10);
        verify(goals).summary(goalId, current.toString());
        verify(goals).summary(goalNoPeriod, current.toString());
        verify(goals).summary(goalNullSummary, current.toString());
        verify(goals, never()).summary(eq(goalPaused), anyString());
        verify(goals, never()).summary(eq(goalInactive), anyString());
        verify(cards).list(accountId);

        ArgumentCaptor<Date> startCaptor = ArgumentCaptor.forClass(Date.class);
        ArgumentCaptor<Date> endCaptor = ArgumentCaptor.forClass(Date.class);
        verify(transactions).findAllByAccountIdAndExecutionDateBetween(eq(accountId), startCaptor.capture(),
                endCaptor.capture(), any(Pageable.class));
        assertThat(startCaptor.getValue()).isEqualTo(CreditCardInvoiceCalculator.toDate(current.atDay(1)));
        assertThat(endCaptor.getValue()).isEqualTo(Date.from(current.atEndOfMonth().plusDays(1)
                .atStartOfDay(ZoneOffset.UTC).toInstant().minusMillis(1)));
    }

    @Test
    void snapshotUsesDefaultHorizonForPastMonthAndClampsFutureMonthTo45Days() {
        when(accounts.get(accountId)).thenReturn(new FinanceAccountResponse(accountId, "Conta",
                FinancialAccountType.PF, BigDecimal.ZERO, BigDecimal.valueOf(100), "BRL", "OWNER"));
        when(dashboard.summary(accountId, 30)).thenReturn(minimalSummary(30));
        when(dashboard.summary(accountId, 45)).thenReturn(minimalSummary(45));
        when(dashboard.reports(accountId, 3)).thenReturn(minimalReports());
        when(dashboard.pending(accountId, 15)).thenReturn(minimalPending());
        when(goals.list(accountId, 0, 10)).thenReturn(new PageImpl<>(List.of()));
        when(cards.list(accountId)).thenReturn(List.of());
        when(transactions.findAllByAccountIdAndExecutionDateBetween(eq(accountId), any(Date.class), any(Date.class),
                any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));

        AssistantSnapshotResponse past = service.snapshot(accountId, "2020-01");

        assertThat(past.month()).isEqualTo("2020-01");
        assertThat(past.cash()).isNull();
        assertThat(past.investments()).isNull();
        assertThat(past.netWorth()).isNull();
        assertThat(past.livingCost()).isNull();
        assertThat(past.topCategories()).isEmpty();
        assertThat(past.pending()).isEmpty();
        assertThat(past.monthly()).isEmpty();
        assertThat(past.totals()).isNull();
        assertThat(past.goals()).isEmpty();
        assertThat(past.cards()).isEmpty();
        assertThat(past.transactions()).isEmpty();
        assertThat(past.account().id()).isEqualTo(accountId);
        verify(dashboard).summary(accountId, 30);

        YearMonth futureMonth = YearMonth.from(today).plusMonths(2);
        AssistantSnapshotResponse future = service.snapshot(accountId, futureMonth.toString());

        assertThat(future.month()).isEqualTo(futureMonth.toString());
        verify(dashboard).summary(accountId, 45);
        verify(goals, never()).summary(any(), anyString());

        ArgumentCaptor<Date> startCaptor = ArgumentCaptor.forClass(Date.class);
        ArgumentCaptor<Date> endCaptor = ArgumentCaptor.forClass(Date.class);
        verify(transactions, times(2)).findAllByAccountIdAndExecutionDateBetween(eq(accountId),
                startCaptor.capture(), endCaptor.capture(), any(Pageable.class));
        YearMonth pastMonth = YearMonth.of(2020, 1);
        assertThat(startCaptor.getAllValues().get(0)).isEqualTo(CreditCardInvoiceCalculator.toDate(pastMonth.atDay(1)));
        assertThat(endCaptor.getAllValues().get(0)).isEqualTo(Date.from(pastMonth.atEndOfMonth().plusDays(1)
                .atStartOfDay(ZoneOffset.UTC).toInstant().minusMillis(1)));
        assertThat(startCaptor.getAllValues().get(1))
                .isEqualTo(CreditCardInvoiceCalculator.toDate(futureMonth.atDay(1)));
        assertThat(endCaptor.getAllValues().get(1)).isEqualTo(Date.from(futureMonth.atEndOfMonth().plusDays(1)
                .atStartOfDay(ZoneOffset.UTC).toInstant().minusMillis(1)));
    }

    @Test
    void snapshotRejectsInvalidMonthFormat() {
        assertThatThrownBy(() -> service.snapshot(accountId, "2026/11"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Month must be in the YYYY-MM format");

        verify(accounts).requireAccess(accountId);
        verify(accounts, never()).get(anyString());
        verifyNoInteractions(dashboard, goals, cards, transactions);
    }
}
