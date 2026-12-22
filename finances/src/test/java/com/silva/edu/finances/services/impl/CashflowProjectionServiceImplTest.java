package com.silva.edu.finances.services.impl;

import com.silva.edu.finances.domain.dtos.response.CashflowProjectionResponse;
import com.silva.edu.finances.domain.dtos.response.FinanceAccountResponse;
import com.silva.edu.finances.domain.entities.CreditCard;
import com.silva.edu.finances.domain.entities.Recurrence;
import com.silva.edu.finances.domain.entities.Transaction;
import com.silva.edu.finances.domain.enums.CardStatus;
import com.silva.edu.finances.domain.enums.RecurrenceStatus;
import com.silva.edu.finances.domain.enums.RecurrenceType;
import com.silva.edu.finances.domain.enums.TransactionEntryType;
import com.silva.edu.finances.domain.enums.TransactionStatus;
import com.silva.edu.finances.repositories.CreditCardRepository;
import com.silva.edu.finances.repositories.RecurrenceRepository;
import com.silva.edu.finances.repositories.TransactionRepository;
import com.silva.edu.finances.services.FinanceAccountService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CashflowProjectionServiceImplTest {

    @Mock
    private FinanceAccountService accounts;

    @Mock
    private TransactionRepository transactions;

    @Mock
    private RecurrenceRepository recurrences;

    @Mock
    private CreditCardRepository cards;

    @Mock
    private CreditCardInvoiceService invoices;

    private CashflowProjectionServiceImpl service;

    private final String accountId = "ACC-1";
    private final UUID userId = UUID.randomUUID();
    private final LocalDate today = LocalDate.now(ZoneOffset.UTC);

    @BeforeEach
    void setUp() {
        service = new CashflowProjectionServiceImpl(accounts, transactions, recurrences, cards, invoices);
    }

    private void stubAccount(BigDecimal balance) {
        when(accounts.get(accountId)).thenReturn(
                new FinanceAccountResponse(accountId, "Conta", null, BigDecimal.ZERO, balance, "BRL", "OWNER"));
        when(accounts.ownerOf(accountId)).thenReturn(userId);
    }

    private Transaction transaction(String title, String value, boolean income, LocalDate date,
                                    TransactionStatus status, TransactionEntryType entryType, Recurrence recurrence) {
        Transaction transaction = new Transaction();
        transaction.setUserId(userId);
        transaction.setAccountId(accountId);
        transaction.setTitle(title);
        transaction.setValue(value == null ? null : new BigDecimal(value));
        transaction.setIncome(income);
        transaction.setExecutionDate(date == null ? null : CreditCardInvoiceCalculator.toDate(date));
        transaction.setStatus(status);
        transaction.setEntryType(entryType);
        transaction.setRecurrence(recurrence);
        return transaction;
    }

    private Recurrence recurrence(UUID id, String title, int day, String value, boolean income,
                                  RecurrenceType type, Integer installments, Integer payed,
                                  CreditCard card, String account) {
        Recurrence recurrence = new Recurrence();
        recurrence.setId(id);
        recurrence.setTitle(title);
        recurrence.setDay(day);
        recurrence.setValue(new BigDecimal(value));
        recurrence.setIncome(income);
        recurrence.setType(type);
        recurrence.setInstallments(installments);
        recurrence.setPayed(payed);
        recurrence.setCreditCard(card);
        recurrence.setAccountId(account);
        recurrence.setUserId(userId);
        recurrence.setStatus(RecurrenceStatus.ACTIVE);
        return recurrence;
    }

    private CreditCard card(String name) {
        CreditCard card = new CreditCard();
        card.setId(UUID.randomUUID());
        card.setAccountId(accountId);
        card.setUserId(userId);
        card.setName(name);
        card.setClosingDay(10);
        card.setDueDay(20);
        card.setStatus(CardStatus.ACTIVE);
        return card;
    }

    private static LocalDate scheduledDate(LocalDate today, int monthOffset, int day) {
        YearMonth month = YearMonth.from(today).plusMonths(monthOffset);
        return month.atDay(Math.min(day, month.lengthOfMonth()));
    }

    private static List<LocalDate> monthlyDates(LocalDate today, int horizon, int day) {
        List<LocalDate> dates = new ArrayList<>();
        for (int offset = 0; offset <= horizon / 28 + 2; offset++) {
            LocalDate date = scheduledDate(today, offset, day);
            if (date.isAfter(today) && date.isBefore(today.plusDays(horizon + 1L))) dates.add(date);
        }
        return dates;
    }

    private static List<LocalDate> nextInstallmentDates(LocalDate today, int day, int count) {
        List<LocalDate> dates = new ArrayList<>();
        for (int offset = 0; offset < 24 && dates.size() < count; offset++) {
            LocalDate date = scheduledDate(today, offset, day);
            if (!date.isAfter(today)) continue;
            dates.add(date);
        }
        return dates;
    }

    @SuppressWarnings("unchecked")
    private static CreditCardInvoiceService.Ledger ledgerWith(Map<YearMonth, BigDecimal> purchases) {
        CreditCardInvoiceService.Ledger ledger = new CreditCardInvoiceService.Ledger();
        Map<YearMonth, BigDecimal> target =
                (Map<YearMonth, BigDecimal>) ReflectionTestUtils.getField(ledger, "purchased");
        target.putAll(purchases);
        return ledger;
    }

    private CreditCardInvoiceService.Invoice invoice(CreditCard card, YearMonth month, LocalDate closing,
                                                     LocalDate due, String total, String paid) {
        return new CreditCardInvoiceService.Invoice(card, month, closing, due,
                new BigDecimal(total), new BigDecimal(paid));
    }

    private Recurrence scheduledRecurrence() {
        Recurrence recurrence = new Recurrence();
        recurrence.setId(UUID.randomUUID());
        return recurrence;
    }

    @Test
    void rejectsHorizonOutsideSupportedRange() {
        assertThatThrownBy(() -> service.project(accountId, -1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Horizon must be between 0 and 366 days");
        assertThatThrownBy(() -> service.project(accountId, 367))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Horizon must be between 0 and 366 days");

        verifyNoInteractions(accounts, transactions, recurrences, cards, invoices);
    }

    @Test
    void projectsConfirmedFutureTransactionsAndFiltersSkippedEntries() {
        stubAccount(BigDecimal.valueOf(100));
        List<Transaction> future = List.of(
                transaction("Salário", "1000", true, today.plusDays(1), TransactionStatus.OK,
                        TransactionEntryType.NORMAL, null),
                transaction("Mercado", "200", false, today.plusDays(2), TransactionStatus.OK,
                        TransactionEntryType.NORMAL, null),
                transaction("Pendente", "50", false, today.plusDays(1), TransactionStatus.PENDING,
                        TransactionEntryType.NORMAL, null),
                transaction("Compra cartão", "70", false, today.plusDays(1), TransactionStatus.OK,
                        TransactionEntryType.CARD, null),
                transaction("Sem data", "30", false, null, TransactionStatus.OK,
                        TransactionEntryType.NORMAL, null));
        when(transactions.findAllByAccountIdAndExecutionDateBetween(eq(accountId), any(Date.class), any(Date.class),
                any())).thenReturn(new PageImpl<>(future));
        when(recurrences.findAllByAccountIdAndStatus(accountId, RecurrenceStatus.ACTIVE)).thenReturn(List.of());
        when(cards.findAllByAccountIdAndStatus(accountId, CardStatus.ACTIVE)).thenReturn(List.of());

        CashflowProjectionResponse response = service.project(accountId, 3);

        ArgumentCaptor<Date> startCaptor = ArgumentCaptor.forClass(Date.class);
        ArgumentCaptor<Date> endCaptor = ArgumentCaptor.forClass(Date.class);
        verify(transactions).findAllByAccountIdAndExecutionDateBetween(eq(accountId), startCaptor.capture(),
                endCaptor.capture(), any());
        assertThat(CreditCardInvoiceCalculator.toLocalDate(startCaptor.getValue())).isEqualTo(today.plusDays(1));
        assertThat(CreditCardInvoiceCalculator.toLocalDate(endCaptor.getValue())).isEqualTo(today.plusDays(4));
        verifyNoInteractions(invoices);

        assertThat(response.accountId()).isEqualTo(accountId);
        assertThat(response.horizonDays()).isEqualTo(3);
        assertThat(response.currentBalance()).isEqualByComparingTo(BigDecimal.valueOf(100));
        assertThat(response.closingBalance()).isEqualByComparingTo(BigDecimal.valueOf(900));
        assertThat(response.confidence()).isEqualTo("LOW");
        assertThat(response.assumptions()).hasSize(6);

        assertThat(response.items()).hasSize(2);
        CashflowProjectionResponse.Item salary = response.items().get(0);
        assertThat(salary.date()).isEqualTo(today.plusDays(1));
        assertThat(salary.title()).isEqualTo("Salário");
        assertThat(salary.amount()).isEqualByComparingTo(BigDecimal.valueOf(1000));
        assertThat(salary.income()).isTrue();
        assertThat(salary.kind()).isEqualTo("TRANSACTION");
        CashflowProjectionResponse.Item market = response.items().get(1);
        assertThat(market.date()).isEqualTo(today.plusDays(2));
        assertThat(market.title()).isEqualTo("Mercado");
        assertThat(market.amount()).isEqualByComparingTo(BigDecimal.valueOf(200));
        assertThat(market.income()).isFalse();
        assertThat(market.kind()).isEqualTo("TRANSACTION");

        assertThat(response.series()).hasSize(4);
        CashflowProjectionResponse.Point opening = response.series().get(0);
        assertThat(opening.date()).isEqualTo(today);
        assertThat(opening.balance()).isEqualByComparingTo(BigDecimal.valueOf(100));
        assertThat(opening.knownIncome()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(opening.knownExpenses()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(opening.estimatedIncome()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(opening.estimatedExpenses()).isEqualByComparingTo(BigDecimal.ZERO);

        CashflowProjectionResponse.Point dayOne = response.series().get(1);
        assertThat(dayOne.date()).isEqualTo(today.plusDays(1));
        assertThat(dayOne.knownIncome()).isEqualByComparingTo(BigDecimal.valueOf(1000));
        assertThat(dayOne.knownExpenses()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(dayOne.balance()).isEqualByComparingTo(BigDecimal.valueOf(1100));

        CashflowProjectionResponse.Point dayTwo = response.series().get(2);
        assertThat(dayTwo.knownIncome()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(dayTwo.knownExpenses()).isEqualByComparingTo(BigDecimal.valueOf(200));
        assertThat(dayTwo.balance()).isEqualByComparingTo(BigDecimal.valueOf(900));

        assertThat(response.series().get(3).balance()).isEqualByComparingTo(BigDecimal.valueOf(900));
    }

    @Test
    void projectsMonthlyInstallmentRecurrencesWithDedupAndIgnoresCardOrForeignRecurrences() {
        stubAccount(BigDecimal.ZERO);
        UUID dedupId = UUID.randomUUID();
        Recurrence dedupMarker = scheduledRecurrence();
        dedupMarker.setId(dedupId);
        LocalDate collisionDate = today.plusDays(2);
        Transaction scheduled = transaction("Ocorrência", "10", false, collisionDate, TransactionStatus.OK,
                TransactionEntryType.NORMAL, dedupMarker);
        when(transactions.findAllByAccountIdAndExecutionDateBetween(eq(accountId), any(Date.class), any(Date.class),
                any())).thenReturn(new PageImpl<>(List.of(scheduled)));
        when(cards.findAllByAccountIdAndStatus(accountId, CardStatus.ACTIVE)).thenReturn(List.of());

        int horizon = 120;
        CreditCard onCard = card("Cartão");
        Recurrence monthly = recurrence(UUID.randomUUID(), "Sem cartão", 15, "500", false,
                RecurrenceType.MONTH, null, null, null, accountId);
        Recurrence monthlyCard = recurrence(UUID.randomUUID(), "No cartão", 15, "100", false,
                RecurrenceType.MONTH, null, null, onCard, accountId);
        Recurrence otherAccount = recurrence(UUID.randomUUID(), "Outra conta", 15, "100", false,
                RecurrenceType.MONTH, null, null, null, "OTHER");
        Recurrence nullAccount = recurrence(UUID.randomUUID(), "Sem conta", 15, "100", false,
                RecurrenceType.MONTH, null, null, null, null);
        int collisionDay = collisionDate.getDayOfMonth();
        Recurrence dedup = recurrence(dedupId, "Dedup", collisionDay, "20", false,
                RecurrenceType.MONTH, null, null, null, accountId);
        Recurrence installment = recurrence(UUID.randomUUID(), "Parcelado", 10, "75", false,
                RecurrenceType.INSTALLMENT, 3, 1, null, accountId);
        Recurrence fullyPaid = recurrence(UUID.randomUUID(), "Quitado", 10, "75", false,
                RecurrenceType.INSTALLMENT, 2, 2, null, accountId);
        when(recurrences.findAllByAccountIdAndStatus(accountId, RecurrenceStatus.ACTIVE))
                .thenReturn(List.of(monthly, monthlyCard, otherAccount, nullAccount, dedup, installment, fullyPaid));

        CashflowProjectionResponse response = service.project(accountId, horizon);

        List<CashflowProjectionResponse.Item> monthlyItems = response.items().stream()
                .filter(item -> item.title().equals("Sem cartão")).toList();
        assertThat(monthlyItems).extracting(CashflowProjectionResponse.Item::date)
                .containsExactlyElementsOf(monthlyDates(today, horizon, 15));
        assertThat(monthlyItems).allSatisfy(item -> {
            assertThat(item.kind()).isEqualTo("RECURRENCE");
            assertThat(item.amount()).isEqualByComparingTo(BigDecimal.valueOf(500));
            assertThat(item.income()).isFalse();
        });
        assertThat(response.items()).noneMatch(item -> item.title().equals("No cartão"));
        assertThat(response.items()).noneMatch(item -> item.title().equals("Outra conta"));
        assertThat(response.items()).noneMatch(item -> item.title().equals("Sem conta"));
        assertThat(response.items()).noneMatch(item -> item.title().equals("Quitado"));

        List<CashflowProjectionResponse.Item> installmentItems = response.items().stream()
                .filter(item -> item.title().equals("Parcelado")).toList();
        assertThat(installmentItems).extracting(CashflowProjectionResponse.Item::date)
                .containsExactlyElementsOf(nextInstallmentDates(today, 10, 2));
        assertThat(installmentItems).allSatisfy(item -> {
            assertThat(item.kind()).isEqualTo("INSTALLMENT");
            assertThat(item.amount()).isEqualByComparingTo(BigDecimal.valueOf(75));
        });

        List<CashflowProjectionResponse.Item> dedupItems = response.items().stream()
                .filter(item -> item.title().equals("Dedup")).toList();
        assertThat(dedupItems)
                .noneMatch(item -> YearMonth.from(item.date()).equals(YearMonth.from(collisionDate)));
        assertThat(dedupItems).extracting(CashflowProjectionResponse.Item::date)
                .containsExactlyElementsOf(monthlyDates(today, horizon, collisionDay).stream()
                        .filter(date -> !YearMonth.from(date).equals(YearMonth.from(collisionDate))).toList());
        assertThat(response.items()).anySatisfy(item -> {
            assertThat(item.title()).isEqualTo("Ocorrência");
            assertThat(item.date()).isEqualTo(collisionDate);
            assertThat(item.kind()).isEqualTo("TRANSACTION");
        });

        assertThat(response.series()).hasSize(horizon + 1);
        assertThat(response.items()).allSatisfy(item -> {
            assertThat(item.date()).isAfter(today);
            assertThat(item.date()).isBefore(today.plusDays(horizon + 1L));
        });
        verifyNoInteractions(invoices);
    }

    @Test
    void projectsOpenCardInvoicesDueWithinHorizon() {
        stubAccount(BigDecimal.valueOf(1000));
        when(transactions.findAllByAccountIdAndExecutionDateBetween(eq(accountId), any(Date.class), any(Date.class),
                any())).thenReturn(new PageImpl<>(List.of()));
        when(recurrences.findAllByAccountIdAndStatus(accountId, RecurrenceStatus.ACTIVE)).thenReturn(List.of());
        CreditCard card = card("Cartão");
        when(cards.findAllByAccountIdAndStatus(accountId, CardStatus.ACTIVE)).thenReturn(List.of(card));

        YearMonth monthOne = YearMonth.from(today).plusMonths(1);
        YearMonth monthOverdue = YearMonth.from(today).plusMonths(2);
        YearMonth monthFarDue = YearMonth.from(today).plusMonths(3);
        YearMonth monthSettled = YearMonth.from(today).plusMonths(4);
        YearMonth monthOld = YearMonth.from(today).minusMonths(37);
        LocalDate firstClosing = YearMonth.from(today).minusMonths(CreditCardInvoiceCalculator.LOOKBACK_MONTHS).atDay(1);

        Map<YearMonth, BigDecimal> purchases = new HashMap<>();
        purchases.put(monthOne, BigDecimal.valueOf(100));
        purchases.put(monthOverdue, BigDecimal.valueOf(80));
        purchases.put(monthFarDue, BigDecimal.valueOf(40));
        purchases.put(monthSettled, BigDecimal.valueOf(50));
        purchases.put(monthOld, BigDecimal.valueOf(10));
        CreditCardInvoiceService.Ledger ledger = ledgerWith(purchases);

        int horizon = 60;
        when(invoices.ledger(card, userId, today.plusDays(horizon))).thenReturn(ledger);
        when(invoices.invoice(card, ledger, monthOne)).thenReturn(
                invoice(card, monthOne, today.plusDays(1), today.plusDays(10), "100", "30"));
        when(invoices.invoice(card, ledger, monthOverdue)).thenReturn(
                invoice(card, monthOverdue, today, today.minusDays(3), "80", "0"));
        when(invoices.invoice(card, ledger, monthFarDue)).thenReturn(
                invoice(card, monthFarDue, today.plusDays(1), today.plusDays(61), "40", "0"));
        when(invoices.invoice(card, ledger, monthSettled)).thenReturn(
                invoice(card, monthSettled, today.plusDays(1), today.plusDays(8), "50", "50"));
        when(invoices.invoice(card, ledger, monthOld)).thenReturn(
                invoice(card, monthOld, firstClosing.minusDays(1), today.plusDays(5), "10", "0"));

        CashflowProjectionResponse response = service.project(accountId, horizon);

        assertThat(response.items()).hasSize(2);
        CashflowProjectionResponse.Item overdue = response.items().get(0);
        assertThat(overdue.date()).isEqualTo(today.plusDays(1));
        assertThat(overdue.title()).isEqualTo("Fatura Cartão " + monthOverdue);
        assertThat(overdue.amount()).isEqualByComparingTo(BigDecimal.valueOf(80));
        assertThat(overdue.income()).isFalse();
        assertThat(overdue.kind()).isEqualTo("INVOICE");

        CashflowProjectionResponse.Item dueLater = response.items().get(1);
        assertThat(dueLater.date()).isEqualTo(today.plusDays(10));
        assertThat(dueLater.title()).isEqualTo("Fatura Cartão " + monthOne);
        assertThat(dueLater.amount()).isEqualByComparingTo(BigDecimal.valueOf(70));
        assertThat(dueLater.income()).isFalse();
        assertThat(dueLater.kind()).isEqualTo("INVOICE");

        assertThat(response.series().get(1).knownExpenses()).isEqualByComparingTo(BigDecimal.valueOf(80));
        assertThat(response.series().get(1).balance()).isEqualByComparingTo(BigDecimal.valueOf(920));
        assertThat(response.series().get(horizon).balance()).isEqualByComparingTo(BigDecimal.valueOf(850));
        assertThat(response.closingBalance()).isEqualByComparingTo(BigDecimal.valueOf(850));
    }

    @Test
    void averagesVariableHistoryAndReportsMediumConfidence() {
        stubAccount(BigDecimal.valueOf(100));
        when(transactions.findAllByAccountIdAndExecutionDateBetween(eq(accountId), any(Date.class), any(Date.class),
                any())).thenReturn(new PageImpl<>(List.of()));
        when(recurrences.findAllByAccountIdAndStatus(accountId, RecurrenceStatus.ACTIVE)).thenReturn(List.of());
        when(cards.findAllByAccountIdAndStatus(accountId, CardStatus.ACTIVE)).thenReturn(List.of());
        when(transactions.sumVariableHistory(eq(userId), eq(accountId), any(Date.class), any(Date.class)))
                .thenReturn(List.of(
                        new Object[]{Boolean.TRUE, new BigDecimal("600.0000"), 10L},
                        new Object[]{Boolean.FALSE, new BigDecimal("300.0000"), 12L}));

        CashflowProjectionResponse response = service.project(accountId, 1);

        ArgumentCaptor<Date> fromCaptor = ArgumentCaptor.forClass(Date.class);
        ArgumentCaptor<Date> toCaptor = ArgumentCaptor.forClass(Date.class);
        verify(transactions).sumVariableHistory(eq(userId), eq(accountId), fromCaptor.capture(), toCaptor.capture());
        LocalDate expectedFrom = YearMonth.from(today).minusMonths(6).atDay(1);
        LocalDate expectedTo = YearMonth.from(today).atDay(1);
        assertThat(CreditCardInvoiceCalculator.toLocalDate(fromCaptor.getValue())).isEqualTo(expectedFrom);
        assertThat(CreditCardInvoiceCalculator.toLocalDate(toCaptor.getValue())).isEqualTo(expectedTo);

        LocalDate tomorrow = today.plusDays(1);
        BigDecimal averageIncome = new BigDecimal("100.0000");
        BigDecimal averageExpenses = new BigDecimal("50.0000");
        BigDecimal estimatedIncome = averageIncome.divide(BigDecimal.valueOf(tomorrow.lengthOfMonth()), 4,
                RoundingMode.HALF_UP);
        BigDecimal estimatedExpenses = averageExpenses.divide(BigDecimal.valueOf(tomorrow.lengthOfMonth()), 4,
                RoundingMode.HALF_UP);

        assertThat(response.confidence()).isEqualTo("MEDIUM");
        assertThat(response.items()).isEmpty();
        assertThat(response.series()).hasSize(2);
        CashflowProjectionResponse.Point tomorrowPoint = response.series().get(1);
        assertThat(tomorrowPoint.date()).isEqualTo(tomorrow);
        assertThat(tomorrowPoint.estimatedIncome()).isEqualByComparingTo(estimatedIncome);
        assertThat(tomorrowPoint.estimatedExpenses()).isEqualByComparingTo(estimatedExpenses);
        assertThat(tomorrowPoint.balance())
                .isEqualByComparingTo(BigDecimal.valueOf(100).add(estimatedIncome).subtract(estimatedExpenses));
        assertThat(response.closingBalance()).isEqualByComparingTo(tomorrowPoint.balance());
    }

    @Test
    void confidenceDependsOnVariableHistorySampleCount() {
        stubAccount(BigDecimal.ZERO);
        when(transactions.findAllByAccountIdAndExecutionDateBetween(eq(accountId), any(Date.class), any(Date.class),
                any())).thenReturn(new PageImpl<>(List.of()));
        when(recurrences.findAllByAccountIdAndStatus(accountId, RecurrenceStatus.ACTIVE)).thenReturn(List.of());
        when(cards.findAllByAccountIdAndStatus(accountId, CardStatus.ACTIVE)).thenReturn(List.of());
        when(transactions.sumVariableHistory(eq(userId), eq(accountId), any(Date.class), any(Date.class)))
                .thenReturn(List.<Object[]>of(new Object[]{Boolean.TRUE, BigDecimal.ZERO, 24L}))
                .thenReturn(List.<Object[]>of(new Object[]{Boolean.FALSE, BigDecimal.ZERO, 6L}))
                .thenReturn(List.<Object[]>of(new Object[]{Boolean.TRUE, BigDecimal.ZERO, 5L}));

        CashflowProjectionResponse high = service.project(accountId, 0);
        CashflowProjectionResponse medium = service.project(accountId, 0);
        CashflowProjectionResponse low = service.project(accountId, 0);

        assertThat(high.confidence()).isEqualTo("HIGH");
        assertThat(medium.confidence()).isEqualTo("MEDIUM");
        assertThat(low.confidence()).isEqualTo("LOW");
        assertThat(high.series()).hasSize(1);
        assertThat(medium.series()).hasSize(1);
        assertThat(low.series()).hasSize(1);
        verify(invoices, never()).ledger(any(), any(), any());
    }
}
