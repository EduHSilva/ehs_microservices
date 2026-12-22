package com.silva.edu.finances.services.impl;

import com.silva.edu.finances.domain.dtos.response.CashflowProjectionResponse;
import com.silva.edu.finances.domain.dtos.response.DashboardPendingResponse;
import com.silva.edu.finances.domain.dtos.response.DashboardReportResponse;
import com.silva.edu.finances.domain.dtos.response.DashboardSummaryResponse;
import com.silva.edu.finances.domain.dtos.response.FinanceAccountResponse;
import com.silva.edu.finances.domain.dtos.response.InvestmentSummaryResponse;
import com.silva.edu.finances.domain.entities.CreditCard;
import com.silva.edu.finances.domain.entities.MonthlyGoal;
import com.silva.edu.finances.domain.entities.Recurrence;
import com.silva.edu.finances.domain.entities.Transaction;
import com.silva.edu.finances.domain.enums.CardStatus;
import com.silva.edu.finances.domain.enums.CategoryClassification;
import com.silva.edu.finances.domain.enums.RecurrenceStatus;
import com.silva.edu.finances.domain.enums.TransactionStatus;
import com.silva.edu.finances.repositories.CreditCardRepository;
import com.silva.edu.finances.repositories.GoalContributionRepository;
import com.silva.edu.finances.repositories.MonthlyGoalRepository;
import com.silva.edu.finances.repositories.RecurrenceRepository;
import com.silva.edu.finances.repositories.TransactionRepository;
import com.silva.edu.finances.services.CashflowProjectionService;
import com.silva.edu.finances.services.CategoryService;
import com.silva.edu.finances.services.FinanceAccountService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DashboardServiceImplFlowTest {

    @Mock private FinanceAccountService accounts;
    @Mock private TransactionRepository transactions;
    @Mock private RecurrenceRepository recurrences;
    @Mock private CategoryService categories;
    @Mock private RecurrenceMaterializer materializer;
    @Mock private CashflowProjectionService projections;
    @Mock private MonthlyGoalRepository goals;
    @Mock private GoalContributionRepository contributions;
    @Mock private CreditCardRepository cards;
    @Mock private CreditCardInvoiceService invoices;
    @InjectMocks private DashboardServiceImpl service;

    private final LocalDate today = LocalDate.now(ZoneOffset.UTC);
    private final YearMonth currentMonth = YearMonth.from(today);

    @Test
    void pendingAggregatesTransactionsRecurrencesInvoicesAndTransfersSorted() {
        String accountId = "ACC";
        UUID owner = UUID.randomUUID();
        UUID txId = UUID.randomUUID();
        UUID recurrenceId = UUID.randomUUID();
        UUID cardId = UUID.randomUUID();
        UUID transferId = UUID.randomUUID();
        LocalDate dueDate = today.plusDays(1);
        CreditCard card = card(cardId, accountId, "Cartão");
        Transaction pendingTransaction = transaction(txId, accountId, "Aluguel",
                BigDecimal.valueOf(100), false, TransactionStatus.PENDING, today.plusDays(2));
        Recurrence recurrence = recurrence(recurrenceId, accountId, "Recorrência",
                today.getDayOfMonth(), BigDecimal.valueOf(50), false);
        CreditCardInvoiceService.Invoice openInvoice = new CreditCardInvoiceService.Invoice(card,
                YearMonth.from(dueDate), dueDate.minusDays(5), dueDate,
                BigDecimal.valueOf(100), BigDecimal.valueOf(40));
        CreditCardInvoiceService.Invoice farInvoice = new CreditCardInvoiceService.Invoice(card,
                YearMonth.from(dueDate), dueDate.minusDays(5), today.plusDays(6),
                BigDecimal.valueOf(100), BigDecimal.ZERO);
        Transaction transferLeg = transaction(UUID.randomUUID(), accountId, "Transferência para B",
                BigDecimal.valueOf(25), false, TransactionStatus.OK, today.plusDays(3));
        transferLeg.setTransferId(transferId);
        Transaction pendingTransfer = transaction(UUID.randomUUID(), accountId, "Transferência pendente",
                BigDecimal.TEN, false, TransactionStatus.PENDING, today.plusDays(1));
        pendingTransfer.setTransferId(UUID.randomUUID());
        Transaction legWithoutTransferId = transaction(UUID.randomUUID(), accountId, "Sem transferência",
                BigDecimal.TEN, false, TransactionStatus.OK, today.plusDays(1));

        when(accounts.ownerOf(accountId)).thenReturn(owner);
        when(transactions.findAllByAccountIdAndStatusAndExecutionDateLessThanEqualOrderByExecutionDateAsc(
                eq(accountId), eq(TransactionStatus.PENDING), any(Date.class)))
                .thenReturn(List.of(pendingTransaction));
        when(recurrences.findAllByAccountIdAndStatus(accountId, RecurrenceStatus.PENDING))
                .thenReturn(List.of(recurrence));
        when(cards.findAllByAccountIdAndStatus(accountId, CardStatus.ACTIVE)).thenReturn(List.of(card));
        when(invoices.openInvoices(card, owner, today)).thenReturn(List.of(openInvoice, farInvoice));
        when(transactions.findTransfersBetween(eq(accountId), any(Date.class), any(Date.class)))
                .thenReturn(List.of(transferLeg, pendingTransfer, legWithoutTransferId));

        DashboardPendingResponse response = service.pending(accountId, 5);

        verify(accounts).requireAccess(accountId);
        verify(materializer).materialize(accountId);
        assertThat(response.accountId()).isEqualTo(accountId);
        assertThat(response.horizonDays()).isEqualTo(5);
        assertThat(response.items()).hasSize(4);
        assertThat(response.items().get(0).id()).isEqualTo(recurrenceId);
        assertThat(response.items().get(0).kind()).isEqualTo("RECURRENCE");
        assertThat(response.items().get(0).title()).isEqualTo("Recorrência");
        assertThat(response.items().get(0).amount()).isEqualByComparingTo(BigDecimal.valueOf(50));
        assertThat(response.items().get(0).income()).isFalse();
        assertThat(response.items().get(0).date()).isEqualTo(today);
        assertThat(response.items().get(0).status()).isEqualTo("PENDING");

        assertThat(response.items().get(1).id()).isEqualTo(cardId);
        assertThat(response.items().get(1).kind()).isEqualTo("INVOICE");
        assertThat(response.items().get(1).title()).isEqualTo(
                "Fatura Cartão " + DateTimeFormatter.ofPattern("MM/yyyy").format(dueDate));
        assertThat(response.items().get(1).amount()).isEqualByComparingTo(BigDecimal.valueOf(60));
        assertThat(response.items().get(1).income()).isFalse();
        assertThat(response.items().get(1).date()).isEqualTo(dueDate);
        assertThat(response.items().get(1).status()).isEqualTo("PARTIAL");

        assertThat(response.items().get(2).id()).isEqualTo(txId);
        assertThat(response.items().get(2).kind()).isEqualTo("TRANSACTION");
        assertThat(response.items().get(2).title()).isEqualTo("Aluguel");
        assertThat(response.items().get(2).amount()).isEqualByComparingTo(BigDecimal.valueOf(100));
        assertThat(response.items().get(2).date()).isEqualTo(today.plusDays(2));

        assertThat(response.items().get(3).id()).isEqualTo(transferId);
        assertThat(response.items().get(3).kind()).isEqualTo("TRANSFER");
        assertThat(response.items().get(3).title()).isEqualTo("Transferência para B");
        assertThat(response.items().get(3).amount()).isEqualByComparingTo(BigDecimal.valueOf(25));
        assertThat(response.items().get(3).date()).isEqualTo(today.plusDays(3));
        assertThat(response.items().get(3).status()).isEqualTo("OK");
    }

    @Test
    void pendingSkipsItemsOutsideHorizonAndInvalidTransfers() {
        String accountId = "ACC";
        UUID owner = UUID.randomUUID();
        CreditCard card = card(UUID.randomUUID(), accountId, "Cartão");
        Recurrence farRecurrence = recurrence(UUID.randomUUID(), accountId, "Distante",
                today.plusDays(10).getDayOfMonth(), BigDecimal.TEN, false);
        CreditCardInvoiceService.Invoice farInvoice = new CreditCardInvoiceService.Invoice(card,
                currentMonth, today, today.plusDays(3), BigDecimal.valueOf(100), BigDecimal.ZERO);
        Transaction pendingLeg = transaction(UUID.randomUUID(), accountId, "Pendente",
                BigDecimal.TEN, false, TransactionStatus.PENDING, today);
        pendingLeg.setTransferId(UUID.randomUUID());
        Transaction noTransferLeg = transaction(UUID.randomUUID(), accountId, "Sem id",
                BigDecimal.TEN, false, TransactionStatus.OK, today);

        when(accounts.ownerOf(accountId)).thenReturn(owner);
        when(transactions.findAllByAccountIdAndStatusAndExecutionDateLessThanEqualOrderByExecutionDateAsc(
                eq(accountId), eq(TransactionStatus.PENDING), any(Date.class))).thenReturn(List.of());
        when(recurrences.findAllByAccountIdAndStatus(accountId, RecurrenceStatus.PENDING))
                .thenReturn(List.of(farRecurrence));
        when(cards.findAllByAccountIdAndStatus(accountId, CardStatus.ACTIVE)).thenReturn(List.of(card));
        when(invoices.openInvoices(card, owner, today)).thenReturn(List.of(farInvoice));
        when(transactions.findTransfersBetween(eq(accountId), any(Date.class), any(Date.class)))
                .thenReturn(List.of(pendingLeg, noTransferLeg));

        DashboardPendingResponse response = service.pending(accountId, 0);

        assertThat(response.items()).isEmpty();
        verify(invoices, times(1)).openInvoices(card, owner, today);
    }

    @Test
    void pendingShowsOverdueInvoiceUsingTodayAsDate() {
        String accountId = "ACC";
        UUID owner = UUID.randomUUID();
        UUID cardId = UUID.randomUUID();
        CreditCard card = card(cardId, accountId, "Cartão");
        LocalDate overdueDue = today.minusDays(3);
        CreditCardInvoiceService.Invoice overdue = new CreditCardInvoiceService.Invoice(card,
                YearMonth.from(overdueDue), overdueDue.minusDays(5), overdueDue,
                BigDecimal.valueOf(200), BigDecimal.valueOf(50));

        when(accounts.ownerOf(accountId)).thenReturn(owner);
        when(transactions.findAllByAccountIdAndStatusAndExecutionDateLessThanEqualOrderByExecutionDateAsc(
                eq(accountId), eq(TransactionStatus.PENDING), any(Date.class))).thenReturn(List.of());
        when(recurrences.findAllByAccountIdAndStatus(accountId, RecurrenceStatus.PENDING))
                .thenReturn(List.of());
        when(cards.findAllByAccountIdAndStatus(accountId, CardStatus.ACTIVE)).thenReturn(List.of(card));
        when(invoices.openInvoices(card, owner, today)).thenReturn(List.of(overdue));
        when(transactions.findTransfersBetween(eq(accountId), any(Date.class), any(Date.class)))
                .thenReturn(List.of());

        DashboardPendingResponse response = service.pending(accountId, 5);

        assertThat(response.items()).hasSize(1);
        assertThat(response.items().get(0).kind()).isEqualTo("INVOICE");
        assertThat(response.items().get(0).date()).isEqualTo(today);
        assertThat(response.items().get(0).amount()).isEqualByComparingTo(BigDecimal.valueOf(150));
    }

    @Test
    void investmentsAggregatesContributionsWithdrawalsAndCurrency() {
        String accountId = "ACC";
        UUID owner = UUID.randomUUID();
        when(accounts.get(accountId)).thenReturn(new FinanceAccountResponse(accountId, "Conta", null,
                BigDecimal.ZERO, BigDecimal.TEN, "BRL", "OWNER"));
        when(accounts.ownerOf(accountId)).thenReturn(owner);
        when(transactions.sumByClassification(eq(owner), eq(accountId),
                eq(CategoryClassification.INVESTMENT), any(Date.class)))
                .thenReturn(List.of(
                        new Object[]{false, new BigDecimal("500")},
                        new Object[]{true, new BigDecimal("120")}));

        InvestmentSummaryResponse response = service.investments(accountId);

        verify(accounts).requireAccess(accountId);
        verify(categories).ensureInvestmentCategory(owner);
        assertThat(response.accountId()).isEqualTo(accountId);
        assertThat(response.totalContributions()).isEqualByComparingTo(BigDecimal.valueOf(500));
        assertThat(response.totalWithdrawals()).isEqualByComparingTo(BigDecimal.valueOf(120));
        assertThat(response.balance()).isEqualByComparingTo(BigDecimal.valueOf(380));
        assertThat(response.currency()).isEqualTo("BRL");
    }

    @Test
    void investmentsReturnsZeroTotalsWhenThereAreNoRows() {
        String accountId = "ACC";
        UUID owner = UUID.randomUUID();
        when(accounts.get(accountId)).thenReturn(new FinanceAccountResponse(accountId, "Conta", null,
                BigDecimal.ZERO, BigDecimal.ZERO, "USD", "OWNER"));
        when(accounts.ownerOf(accountId)).thenReturn(owner);
        when(transactions.sumByClassification(eq(owner), eq(accountId),
                eq(CategoryClassification.INVESTMENT), any(Date.class))).thenReturn(List.of());

        InvestmentSummaryResponse response = service.investments(accountId);

        assertThat(response.totalContributions()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(response.totalWithdrawals()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(response.balance()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(response.currency()).isEqualTo("USD");
    }

    @Test
    void summaryAggregatesCashInvestmentsLivingCostReserveCategoriesAndCards() {
        String accountId = "ACC";
        UUID owner = UUID.randomUUID();
        UUID reserveGoalId = UUID.randomUUID();
        UUID card1Id = UUID.randomUUID();
        UUID card2Id = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        LocalDate monthStart = currentMonth.atDay(1);
        LocalDate monthToDateEnd = today.plusDays(1);
        LocalDate averageStart = currentMonth.minusMonths(3).atDay(1);
        LocalDate livingCostStart = currentMonth.minusMonths(6).atDay(1);

        when(accounts.ownerOf(accountId)).thenReturn(owner);
        when(projections.project(accountId, 30)).thenReturn(new CashflowProjectionResponse(accountId, 30,
                Instant.now(), BigDecimal.valueOf(1000), BigDecimal.valueOf(800), "MEDIUM",
                List.of(), List.of(), List.of()));
        when(transactions.sumByIncomeBetween(eq(owner), eq(accountId), any(Date.class), any(Date.class)))
                .thenReturn(List.of(
                        new Object[]{true, new BigDecimal("3000")},
                        new Object[]{false, new BigDecimal("1200")}));
        when(transactions.sumByClassificationBetween(eq(owner), eq(accountId),
                eq(CategoryClassification.INVESTMENT), any(Date.class), any(Date.class)))
                .thenReturn(
                        List.of(
                                new Object[]{false, new BigDecimal("200")},
                                new Object[]{true, new BigDecimal("50")}),
                        List.of(
                                new Object[]{false, new BigDecimal("900")},
                                new Object[]{true, new BigDecimal("300")}));
        when(transactions.sumByClassification(eq(owner), eq(accountId),
                eq(CategoryClassification.INVESTMENT), any(Date.class)))
                .thenReturn(List.of(
                        new Object[]{false, new BigDecimal("700")},
                        new Object[]{true, new BigDecimal("100")}));
        when(goals.sumInitialBalances(owner, accountId)).thenReturn(BigDecimal.valueOf(200));
        when(contributions.sumAdjustments(eq(owner), eq(accountId), any(LocalDate.class)))
                .thenReturn(BigDecimal.valueOf(50));
        when(transactions.monthsWithClassificationBetween(eq(owner), eq(accountId),
                eq(CategoryClassification.INVESTMENT), any(Date.class), any(Date.class)))
                .thenReturn(List.<Object[]>of(new Object[]{2026, 8}, new Object[]{2026, 9}, new Object[]{2026, 10}));
        when(transactions.sumByClassificationBetween(eq(owner), eq(accountId),
                eq(CategoryClassification.ESSENTIAL), any(Date.class), any(Date.class)))
                .thenReturn(List.of(
                        new Object[]{false, new BigDecimal("3000")},
                        new Object[]{true, new BigDecimal("100")}));
        when(transactions.monthsWithClassificationBetween(eq(owner), eq(accountId),
                eq(CategoryClassification.ESSENTIAL), any(Date.class), any(Date.class)))
                .thenReturn(List.<Object[]>of(new Object[]{2026, 8}, new Object[]{2026, 9}, new Object[]{2026, 10}));
        MonthlyGoal reserveGoal = new MonthlyGoal();
        reserveGoal.setId(reserveGoalId);
        reserveGoal.setTitle("Reserva");
        reserveGoal.setPeriodMonth("2026-09");
        reserveGoal.setInitialBalance(BigDecimal.valueOf(1000));
        when(goals.findFirstByUserIdAndAccountIdAndReserveTrue(owner, accountId))
                .thenReturn(Optional.of(reserveGoal));
        when(contributions.sumForGoalAndPeriod(eq(reserveGoalId), eq(owner), any(LocalDate.class),
                any(LocalDate.class))).thenReturn(BigDecimal.valueOf(2000));
        when(transactions.topExpenseCategories(eq(owner), eq(accountId), any(Date.class), any(Date.class),
                any(Pageable.class)))
                .thenReturn(List.of(
                        new Object[]{categoryId, "Mercado", "#FF0000", CategoryClassification.ESSENTIAL,
                                new BigDecimal("600")},
                        new Object[]{null, "Sem categoria", null, null, new BigDecimal("400")}));
        CreditCard card1 = card(card1Id, accountId, "Cartão A");
        CreditCard card2 = card(card2Id, accountId, "Cartão B");
        when(cards.findAllByAccountIdAndStatus(accountId, CardStatus.ACTIVE))
                .thenReturn(List.of(card2, card1));
        when(invoices.openInvoices(card1, owner, today)).thenReturn(List.of(
                new CreditCardInvoiceService.Invoice(card1, currentMonth, today.plusDays(2),
                        today.plusDays(10), BigDecimal.valueOf(500), BigDecimal.valueOf(100))));
        when(invoices.openInvoices(card2, owner, today)).thenReturn(List.of(
                new CreditCardInvoiceService.Invoice(card2, currentMonth, today.plusDays(2),
                        today.plusDays(10), BigDecimal.valueOf(100), BigDecimal.valueOf(100))));

        DashboardSummaryResponse response = service.summary(accountId, 30);

        verify(accounts).requireAccess(accountId);
        verify(projections).project(accountId, 30);
        assertThat(response.accountId()).isEqualTo(accountId);
        assertThat(response.horizonDays()).isEqualTo(30);
        assertThat(response.calculatedAt()).isNotNull();

        DashboardSummaryResponse.Cash cash = response.cash();
        assertThat(cash.currentBalance()).isEqualByComparingTo(BigDecimal.valueOf(1000));
        assertThat(cash.monthIncome()).isEqualByComparingTo(BigDecimal.valueOf(2950));
        assertThat(cash.monthExpenses()).isEqualByComparingTo(BigDecimal.valueOf(1000));
        assertThat(cash.monthNet()).isEqualByComparingTo(BigDecimal.valueOf(1950));
        assertThat(cash.projectedClosingBalance()).isEqualByComparingTo(BigDecimal.valueOf(800));

        DashboardSummaryResponse.Investments investments = response.investments();
        assertThat(investments.total()).isEqualByComparingTo(BigDecimal.valueOf(850));
        assertThat(investments.monthContributions()).isEqualByComparingTo(BigDecimal.valueOf(200));
        assertThat(investments.monthWithdrawals()).isEqualByComparingTo(BigDecimal.valueOf(50));
        assertThat(investments.monthNet()).isEqualByComparingTo(BigDecimal.valueOf(150));
        assertThat(investments.projectedClosingBalance()).isEqualByComparingTo(
                new BigDecimal("1050.00"));

        DashboardSummaryResponse.NetWorth netWorth = response.netWorth();
        assertThat(netWorth.current()).isEqualByComparingTo(BigDecimal.valueOf(1450));
        assertThat(netWorth.projected()).isEqualByComparingTo(new BigDecimal("1850.00"));

        DashboardSummaryResponse.LivingCost livingCost = response.livingCost();
        assertThat(livingCost.monthlyAverage()).isEqualByComparingTo(new BigDecimal("1000.00"));
        assertThat(livingCost.months()).isEqualTo(3);
        assertThat(livingCost.total()).isEqualByComparingTo(BigDecimal.valueOf(3000));
        assertThat(livingCost.reserve()).isNotNull();
        assertThat(livingCost.reserve().goalId()).isEqualTo(reserveGoalId.toString());
        assertThat(livingCost.reserve().title()).isEqualTo("Reserva");
        assertThat(livingCost.reserve().total()).isEqualByComparingTo(BigDecimal.valueOf(3000));
        assertThat(livingCost.reserve().months()).isEqualByComparingTo(BigDecimal.valueOf(3));

        assertThat(response.topCategories()).hasSize(2);
        DashboardSummaryResponse.CategoryShare firstShare = response.topCategories().get(0);
        assertThat(firstShare.categoryId()).isEqualTo(categoryId.toString());
        assertThat(firstShare.title()).isEqualTo("Mercado");
        assertThat(firstShare.color()).isEqualTo("#FF0000");
        assertThat(firstShare.amount()).isEqualByComparingTo(BigDecimal.valueOf(600));
        assertThat(firstShare.share()).isEqualByComparingTo(BigDecimal.valueOf(60));
        DashboardSummaryResponse.CategoryShare secondShare = response.topCategories().get(1);
        assertThat(secondShare.categoryId()).isNull();
        assertThat(secondShare.title()).isEqualTo("Sem categoria");
        assertThat(secondShare.color()).isNull();
        assertThat(secondShare.amount()).isEqualByComparingTo(BigDecimal.valueOf(400));
        assertThat(secondShare.share()).isEqualByComparingTo(BigDecimal.valueOf(40));

        DashboardSummaryResponse.Cards summaryCards = response.cards();
        assertThat(summaryCards.openInvoicesTotal()).isEqualByComparingTo(BigDecimal.valueOf(400));
        assertThat(summaryCards.cards()).hasSize(1);
        assertThat(summaryCards.cards().get(0).cardId()).isEqualTo(card1Id);
        assertThat(summaryCards.cards().get(0).name()).isEqualTo("Cartão A");
        assertThat(summaryCards.cards().get(0).total()).isEqualByComparingTo(BigDecimal.valueOf(400));

        ArgumentCaptor<Pageable> pageCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(transactions).topExpenseCategories(eq(owner), eq(accountId), eq(Date.from(monthStart
                .atStartOfDay(ZoneOffset.UTC).toInstant())), eq(Date.from(monthToDateEnd
                .atStartOfDay(ZoneOffset.UTC).toInstant())), pageCaptor.capture());
        assertThat(pageCaptor.getValue().getPageNumber()).isZero();
        assertThat(pageCaptor.getValue().getPageSize()).isEqualTo(5);
        verify(contributions).sumAdjustments(owner, accountId, today.plusDays(1));
        verify(contributions).sumForGoalAndPeriod(reserveGoalId, owner,
                LocalDate.of(2026, 9, 1), today.plusDays(1));
        verify(transactions, times(2)).sumByClassificationBetween(eq(owner), eq(accountId),
                eq(CategoryClassification.INVESTMENT), any(Date.class), any(Date.class));
    }

    @Test
    void summaryHandlesNoReserveFewLivingCostMonthsAndEmptyCards() {
        String accountId = "ACC";
        UUID owner = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        CreditCard card = card(UUID.randomUUID(), accountId, "Cartão");
        when(accounts.ownerOf(accountId)).thenReturn(owner);
        when(projections.project(accountId, 0)).thenReturn(new CashflowProjectionResponse(accountId, 0,
                Instant.now(), BigDecimal.ZERO, BigDecimal.ZERO, "LOW", List.of(), List.of(), List.of()));
        when(transactions.sumByIncomeBetween(eq(owner), eq(accountId), any(Date.class), any(Date.class)))
                .thenReturn(List.of());
        when(transactions.sumByClassificationBetween(eq(owner), eq(accountId),
                eq(CategoryClassification.INVESTMENT), any(Date.class), any(Date.class)))
                .thenReturn(List.of());
        when(transactions.sumByClassification(eq(owner), eq(accountId),
                eq(CategoryClassification.INVESTMENT), any(Date.class))).thenReturn(List.of());
        when(goals.sumInitialBalances(owner, accountId)).thenReturn(null);
        when(contributions.sumAdjustments(eq(owner), eq(accountId), any(LocalDate.class))).thenReturn(null);
        when(transactions.monthsWithClassificationBetween(eq(owner), eq(accountId),
                eq(CategoryClassification.INVESTMENT), any(Date.class), any(Date.class)))
                .thenReturn(List.of());
        when(transactions.sumByClassificationBetween(eq(owner), eq(accountId),
                eq(CategoryClassification.ESSENTIAL), any(Date.class), any(Date.class)))
                .thenReturn(List.of());
        when(transactions.monthsWithClassificationBetween(eq(owner), eq(accountId),
                eq(CategoryClassification.ESSENTIAL), any(Date.class), any(Date.class)))
                .thenReturn(List.<Object[]>of(new Object[]{2026, 9}, new Object[]{2026, 10}));
        when(goals.findFirstByUserIdAndAccountIdAndReserveTrue(owner, accountId))
                .thenReturn(Optional.empty());
        when(transactions.topExpenseCategories(eq(owner), eq(accountId), any(Date.class), any(Date.class),
                any(Pageable.class)))
                .thenReturn(List.<Object[]>of(new Object[]{categoryId, "Lazer", "#00FF00",
                        CategoryClassification.RECREATION, BigDecimal.ZERO}));
        when(cards.findAllByAccountIdAndStatus(accountId, CardStatus.ACTIVE)).thenReturn(List.of(card));
        when(invoices.openInvoices(card, owner, today)).thenReturn(List.of());

        DashboardSummaryResponse response = service.summary(accountId, 0);

        assertThat(response.cash().monthIncome()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(response.cash().monthExpenses()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(response.cash().monthNet()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(response.investments().total()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(response.investments().projectedClosingBalance())
                .isEqualByComparingTo(new BigDecimal("0.00"));
        assertThat(response.netWorth().current()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(response.netWorth().projected()).isEqualByComparingTo(new BigDecimal("0.00"));
        assertThat(response.livingCost().monthlyAverage()).isNull();
        assertThat(response.livingCost().months()).isEqualTo(2);
        assertThat(response.livingCost().total()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(response.livingCost().reserve()).isNull();
        assertThat(response.topCategories()).hasSize(1);
        assertThat(response.topCategories().get(0).share()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(response.topCategories().get(0).amount()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(response.cards().openInvoicesTotal()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(response.cards().cards()).isEmpty();
    }

    @Test
    void reportsClampsMinimumWindowAndAggregatesMonthlyFlowsAndCategories() {
        String accountId = "ACC";
        UUID owner = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        YearMonth firstMonth = currentMonth.minusMonths(2);
        YearMonth secondMonth = firstMonth.plusMonths(1);
        YearMonth outside = currentMonth.minusMonths(5);
        when(accounts.ownerOf(accountId)).thenReturn(owner);
        when(transactions.sumByMonthAndClassificationBetween(eq(owner), eq(accountId),
                any(Date.class), any(Date.class)))
                .thenReturn(List.of(
                        new Object[]{firstMonth.getYear(), firstMonth.getMonthValue(), true,
                                CategoryClassification.ESSENTIAL, new BigDecimal("1000")},
                        new Object[]{firstMonth.getYear(), firstMonth.getMonthValue(), false,
                                CategoryClassification.ESSENTIAL, new BigDecimal("400")},
                        new Object[]{firstMonth.getYear(), firstMonth.getMonthValue(), false,
                                CategoryClassification.RECREATION, new BigDecimal("100")},
                        new Object[]{currentMonth.getYear(), currentMonth.getMonthValue(), true,
                                null, new BigDecimal("2000")},
                        new Object[]{currentMonth.getYear(), currentMonth.getMonthValue(), false,
                                null, new BigDecimal("300")},
                        new Object[]{currentMonth.getYear(), currentMonth.getMonthValue(), false,
                                CategoryClassification.INVESTMENT, new BigDecimal("200")},
                        new Object[]{currentMonth.getYear(), currentMonth.getMonthValue(), true,
                                CategoryClassification.INVESTMENT, new BigDecimal("50")},
                        new Object[]{outside.getYear(), outside.getMonthValue(), false,
                                CategoryClassification.ESSENTIAL, new BigDecimal("999")}));
        when(transactions.topExpenseCategories(eq(owner), eq(accountId), any(Date.class), any(Date.class),
                any(Pageable.class)))
                .thenReturn(List.of(
                        new Object[]{categoryId, "Mercado", "#123456", CategoryClassification.ESSENTIAL,
                                new BigDecimal("500")},
                        new Object[]{null, "Outros", "#654321", null, new BigDecimal("300")}));

        DashboardReportResponse response = service.reports(accountId, 1);

        verify(accounts).requireAccess(accountId);
        assertThat(response.accountId()).isEqualTo(accountId);
        assertThat(response.months()).isEqualTo(3);
        assertThat(response.fromMonth()).isEqualTo(firstMonth.toString());
        assertThat(response.toMonth()).isEqualTo(currentMonth.toString());
        assertThat(response.calculatedAt()).isNotNull();

        DashboardReportResponse.Totals totals = response.totals();
        assertThat(totals.income()).isEqualByComparingTo(BigDecimal.valueOf(3000));
        assertThat(totals.expenses()).isEqualByComparingTo(BigDecimal.valueOf(800));
        assertThat(totals.net()).isEqualByComparingTo(BigDecimal.valueOf(2200));
        assertThat(totals.savingsRate()).isEqualByComparingTo(new BigDecimal("73.3"));
        assertThat(totals.essential()).isEqualByComparingTo(BigDecimal.valueOf(400));
        assertThat(totals.recreation()).isEqualByComparingTo(BigDecimal.valueOf(100));
        assertThat(totals.investments()).isEqualByComparingTo(BigDecimal.valueOf(150));

        assertThat(response.monthly()).hasSize(3);
        DashboardReportResponse.MonthFlow firstFlow = response.monthly().get(0);
        assertThat(firstFlow.month()).isEqualTo(firstMonth.toString());
        assertThat(firstFlow.income()).isEqualByComparingTo(BigDecimal.valueOf(1000));
        assertThat(firstFlow.expenses()).isEqualByComparingTo(BigDecimal.valueOf(500));
        assertThat(firstFlow.net()).isEqualByComparingTo(BigDecimal.valueOf(500));
        assertThat(firstFlow.essential()).isEqualByComparingTo(BigDecimal.valueOf(400));
        assertThat(firstFlow.recreation()).isEqualByComparingTo(BigDecimal.valueOf(100));
        assertThat(firstFlow.investments()).isEqualByComparingTo(BigDecimal.ZERO);

        DashboardReportResponse.MonthFlow emptyFlow = response.monthly().get(1);
        assertThat(emptyFlow.month()).isEqualTo(secondMonth.toString());
        assertThat(emptyFlow.income()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(emptyFlow.expenses()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(emptyFlow.net()).isEqualByComparingTo(BigDecimal.ZERO);

        DashboardReportResponse.MonthFlow currentFlow = response.monthly().get(2);
        assertThat(currentFlow.month()).isEqualTo(currentMonth.toString());
        assertThat(currentFlow.income()).isEqualByComparingTo(BigDecimal.valueOf(2000));
        assertThat(currentFlow.expenses()).isEqualByComparingTo(BigDecimal.valueOf(300));
        assertThat(currentFlow.net()).isEqualByComparingTo(BigDecimal.valueOf(1700));
        assertThat(currentFlow.investments()).isEqualByComparingTo(BigDecimal.valueOf(150));

        assertThat(response.categories()).hasSize(2);
        DashboardReportResponse.CategoryAmount firstCategory = response.categories().get(0);
        assertThat(firstCategory.categoryId()).isEqualTo(categoryId.toString());
        assertThat(firstCategory.title()).isEqualTo("Mercado");
        assertThat(firstCategory.color()).isEqualTo("#123456");
        assertThat(firstCategory.classification()).isEqualTo("ESSENTIAL");
        assertThat(firstCategory.amount()).isEqualByComparingTo(BigDecimal.valueOf(500));
        assertThat(firstCategory.share()).isEqualByComparingTo(new BigDecimal("62.5"));
        DashboardReportResponse.CategoryAmount secondCategory = response.categories().get(1);
        assertThat(secondCategory.categoryId()).isNull();
        assertThat(secondCategory.classification()).isNull();
        assertThat(secondCategory.amount()).isEqualByComparingTo(BigDecimal.valueOf(300));
        assertThat(secondCategory.share()).isEqualByComparingTo(new BigDecimal("37.5"));

        ArgumentCaptor<Pageable> pageCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(transactions).topExpenseCategories(eq(owner), eq(accountId), any(Date.class), any(Date.class),
                pageCaptor.capture());
        assertThat(pageCaptor.getValue().getPageNumber()).isZero();
        assertThat(pageCaptor.getValue().getPageSize()).isEqualTo(8);
    }

    @Test
    void reportsClampsMaximumWindowToTwelveMonths() {
        String accountId = "ACC";
        UUID owner = UUID.randomUUID();
        YearMonth firstMonth = currentMonth.minusMonths(11);
        when(accounts.ownerOf(accountId)).thenReturn(owner);
        when(transactions.sumByMonthAndClassificationBetween(eq(owner), eq(accountId),
                any(Date.class), any(Date.class))).thenReturn(List.of());
        when(transactions.topExpenseCategories(eq(owner), eq(accountId), any(Date.class), any(Date.class),
                any(Pageable.class))).thenReturn(List.of());

        DashboardReportResponse response = service.reports(accountId, 99);

        assertThat(response.months()).isEqualTo(12);
        assertThat(response.fromMonth()).isEqualTo(firstMonth.toString());
        assertThat(response.toMonth()).isEqualTo(currentMonth.toString());
        assertThat(response.monthly()).hasSize(12);
        assertThat(response.monthly().get(0).month()).isEqualTo(firstMonth.toString());
        assertThat(response.monthly().get(11).month()).isEqualTo(currentMonth.toString());
        assertThat(response.totals().income()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(response.totals().expenses()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(response.totals().net()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(response.totals().savingsRate()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(response.categories()).isEmpty();
    }

    private CreditCard card(UUID id, String accountId, String name) {
        CreditCard card = new CreditCard();
        card.setId(id);
        card.setAccountId(accountId);
        card.setName(name);
        card.setStatus(CardStatus.ACTIVE);
        return card;
    }

    private Transaction transaction(UUID id, String accountId, String title, BigDecimal value,
                                    boolean income, TransactionStatus status, LocalDate date) {
        Transaction transaction = new Transaction();
        transaction.setId(id);
        transaction.setAccountId(accountId);
        transaction.setTitle(title);
        transaction.setValue(value);
        transaction.setIncome(income);
        transaction.setStatus(status);
        transaction.setExecutionDate(Date.from(date.atStartOfDay(ZoneOffset.UTC).toInstant()));
        return transaction;
    }

    private Recurrence recurrence(UUID id, String accountId, String title, int day,
                                  BigDecimal value, boolean income) {
        Recurrence recurrence = new Recurrence();
        recurrence.setId(id);
        recurrence.setAccountId(accountId);
        recurrence.setTitle(title);
        recurrence.setDay(day);
        recurrence.setValue(value);
        recurrence.setIncome(income);
        recurrence.setStatus(RecurrenceStatus.PENDING);
        return recurrence;
    }
}
