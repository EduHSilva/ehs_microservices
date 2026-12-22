package com.silva.edu.finances.services.impl;

import com.silva.edu.finances.domain.entities.Category;
import com.silva.edu.finances.domain.entities.CreditCard;
import com.silva.edu.finances.domain.entities.Recurrence;
import com.silva.edu.finances.domain.entities.Transaction;
import com.silva.edu.finances.domain.enums.RecurrenceStatus;
import com.silva.edu.finances.domain.enums.RecurrenceType;
import com.silva.edu.finances.domain.enums.TransactionEntryType;
import com.silva.edu.finances.domain.enums.TransactionStatus;
import com.silva.edu.finances.repositories.RecurrenceRepository;
import com.silva.edu.finances.repositories.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RecurrenceMaterializerTest {

    @Mock
    private RecurrenceRepository recurrences;

    @Mock
    private TransactionRepository transactions;

    private RecurrenceMaterializer materializer;

    private final String accountId = "ACC-1";
    private final UUID userId = UUID.randomUUID();
    private final LocalDate today = LocalDate.now(ZoneOffset.UTC);
    private final YearMonth currentMonth = YearMonth.from(today);

    @BeforeEach
    void setUp() {
        materializer = new RecurrenceMaterializer(recurrences, transactions);
    }

    private static Date toDate(LocalDate date) {
        return Date.from(date.atStartOfDay(ZoneOffset.UTC).toInstant());
    }

    private static Date noonDate(LocalDate date) {
        return Date.from(date.atTime(12, 0).atZone(ZoneOffset.UTC).toInstant());
    }

    private Category category(String title) {
        Category category = new Category();
        category.setId(UUID.randomUUID());
        category.setTitle(title);
        return category;
    }

    private CreditCard card() {
        CreditCard card = new CreditCard();
        card.setId(UUID.randomUUID());
        card.setName("Cartão");
        return card;
    }

    private Recurrence recurrence(UUID id, String recurrenceAccountId, int day, LocalDate created,
                                  RecurrenceType type, Integer installments, Integer payed,
                                  CreditCard card, Category category) {
        Recurrence recurrence = new Recurrence();
        recurrence.setId(id);
        recurrence.setUserId(userId);
        recurrence.setAccountId(recurrenceAccountId);
        recurrence.setTitle("Aluguel");
        recurrence.setValue(BigDecimal.valueOf(500));
        recurrence.setIncome(false);
        recurrence.setDay(day);
        recurrence.setType(type);
        recurrence.setInstallments(installments);
        recurrence.setPayed(payed);
        recurrence.setCreditCard(card);
        recurrence.setCategory(category);
        recurrence.setStatus(RecurrenceStatus.ACTIVE);
        if (created != null) recurrence.setCreatedDate(toDate(created));
        return recurrence;
    }

    private Transaction linkedTransaction(Recurrence recurrence, LocalDate date, TransactionStatus status) {
        Transaction transaction = new Transaction();
        transaction.setId(UUID.randomUUID());
        transaction.setAccountId(accountId);
        transaction.setRecurrence(recurrence);
        if (date != null) transaction.setExecutionDate(toDate(date));
        transaction.setStatus(status);
        return transaction;
    }

    private void stubLinked(List<Transaction> linked) {
        when(transactions.findAllRecurrenceLinkedByAccountId(eq(accountId), any(Date.class), any(Date.class)))
                .thenReturn(linked);
    }

    private List<Transaction> captureSaved(int expected) {
        ArgumentCaptor<Transaction> captor = ArgumentCaptor.forClass(Transaction.class);
        verify(transactions, times(expected)).save(captor.capture());
        return captor.getAllValues();
    }

    private void assertPendingTransaction(Transaction saved, Recurrence recurrence, LocalDate due,
                                          CreditCard card) {
        assertThat(saved.getUserId()).isEqualTo(userId);
        assertThat(saved.getAccountId()).isEqualTo(accountId);
        assertThat(saved.getTitle()).isEqualTo(recurrence.getTitle());
        assertThat(saved.getValue()).isEqualByComparingTo(recurrence.getValue());
        assertThat(saved.isIncome()).isEqualTo(recurrence.isIncome());
        assertThat(saved.getCategory()).isSameAs(recurrence.getCategory());
        assertThat(saved.getRecurrence()).isSameAs(recurrence);
        assertThat(saved.getCreditCard()).isSameAs(card);
        assertThat(saved.getEntryType()).isEqualTo(card == null ? TransactionEntryType.NORMAL
                : TransactionEntryType.CARD);
        assertThat(saved.getStatus()).isEqualTo(TransactionStatus.PENDING);
        assertThat(saved.getExecutionDate()).isEqualTo(noonDate(due));
        ZonedDateTime utc = saved.getExecutionDate().toInstant().atZone(ZoneOffset.UTC);
        assertThat(utc.toLocalDate()).isEqualTo(due);
        assertThat(utc.getHour()).isEqualTo(12);
        assertThat(utc.getMinute()).isZero();
    }

    @Test
    void materializesRecurrenceFromCreatedMonthUntilCurrentMonth() {
        YearMonth createdMonth = currentMonth.minusMonths(2);
        Recurrence recurrence = recurrence(UUID.randomUUID(), accountId, 1, createdMonth.atDay(1),
                RecurrenceType.MONTH, null, null, null, category("Moradia"));
        when(recurrences.findAllForUpdate(accountId, RecurrenceStatus.ACTIVE)).thenReturn(List.of(recurrence));
        stubLinked(List.of());

        materializer.materialize(accountId);

        ArgumentCaptor<Date> startCaptor = ArgumentCaptor.forClass(Date.class);
        ArgumentCaptor<Date> endCaptor = ArgumentCaptor.forClass(Date.class);
        verify(transactions).findAllRecurrenceLinkedByAccountId(eq(accountId), startCaptor.capture(),
                endCaptor.capture());
        assertThat(startCaptor.getValue()).isEqualTo(toDate(currentMonth.minusMonths(12).atDay(1)));
        assertThat(endCaptor.getValue()).isEqualTo(toDate(today.plusDays(1)));

        List<Transaction> saved = captureSaved(3);
        assertThat(saved).extracting(transaction ->
                        transaction.getExecutionDate().toInstant().atZone(ZoneOffset.UTC).toLocalDate())
                .containsExactly(createdMonth.atDay(1), createdMonth.plusMonths(1).atDay(1),
                        currentMonth.atDay(1));
        assertThat(saved).allSatisfy(transaction -> assertPendingTransaction(transaction, recurrence,
                transaction.getExecutionDate().toInstant().atZone(ZoneOffset.UTC).toLocalDate(), null));
    }

    @Test
    void skipsMonthsAlreadyMaterializedAndInvalidLinkedTransactions() {
        YearMonth createdMonth = currentMonth.minusMonths(2);
        Recurrence recurrence = recurrence(UUID.randomUUID(), accountId, 1, createdMonth.atDay(1),
                RecurrenceType.MONTH, null, null, null, null);
        Transaction existingConfirmed = linkedTransaction(recurrence, currentMonth.minusMonths(1).atDay(5),
                TransactionStatus.OK);
        Transaction nullRecurrence = new Transaction();
        Transaction nullExecutionDate = linkedTransaction(recurrence, null, TransactionStatus.PENDING);
        Recurrence otherRecurrence = recurrence(UUID.randomUUID(), accountId, 1, null,
                RecurrenceType.MONTH, null, null, null, null);
        Transaction otherRecurrenceTxn = linkedTransaction(otherRecurrence, currentMonth.minusMonths(1).atDay(10),
                TransactionStatus.OK);
        when(recurrences.findAllForUpdate(accountId, RecurrenceStatus.ACTIVE)).thenReturn(List.of(recurrence));
        stubLinked(List.of(nullRecurrence, nullExecutionDate, existingConfirmed, otherRecurrenceTxn));

        materializer.materialize(accountId);

        List<Transaction> saved = captureSaved(2);
        assertThat(saved).extracting(transaction ->
                        YearMonth.from(transaction.getExecutionDate().toInstant().atZone(ZoneOffset.UTC).toLocalDate()))
                .containsExactly(createdMonth, currentMonth);
        assertThat(saved).allSatisfy(transaction -> assertPendingTransaction(transaction, recurrence,
                transaction.getExecutionDate().toInstant().atZone(ZoneOffset.UTC).toLocalDate(), null));
    }

    @Test
    void capsInstallmentMaterializationByRemainingInstallmentsAndExistingPendingCount() {
        YearMonth startMonth = currentMonth.minusMonths(4);
        Recurrence recurrence = recurrence(UUID.randomUUID(), accountId, 1, startMonth.atDay(1),
                RecurrenceType.INSTALLMENT, 3, 1, null, null);
        Transaction pendingExisting = linkedTransaction(recurrence, startMonth.atDay(1), TransactionStatus.PENDING);
        when(recurrences.findAllForUpdate(accountId, RecurrenceStatus.ACTIVE)).thenReturn(List.of(recurrence));
        stubLinked(List.of(pendingExisting));

        materializer.materialize(accountId);

        List<Transaction> saved = captureSaved(1);
        LocalDate due = startMonth.plusMonths(1).atDay(1);
        assertThat(saved.get(0).getExecutionDate()).isEqualTo(noonDate(due));
        assertPendingTransaction(saved.get(0), recurrence, due, null);
    }

    @Test
    void doesNotMaterializeInstallmentsWithoutRemainingCount() {
        YearMonth startMonth = currentMonth.minusMonths(4);
        Recurrence fullyPaid = recurrence(UUID.randomUUID(), accountId, 1, startMonth.atDay(1),
                RecurrenceType.INSTALLMENT, 2, 2, null, null);
        Recurrence nullInstallments = recurrence(UUID.randomUUID(), accountId, 1, startMonth.atDay(1),
                RecurrenceType.INSTALLMENT, null, null, null, null);
        when(recurrences.findAllForUpdate(accountId, RecurrenceStatus.ACTIVE))
                .thenReturn(List.of(fullyPaid, nullInstallments));
        stubLinked(List.of());

        materializer.materialize(accountId);

        verify(transactions, never()).save(any());
    }

    @Test
    void materializesSingleInstallmentWhenPayedIsNull() {
        YearMonth startMonth = currentMonth.minusMonths(2);
        Recurrence recurrence = recurrence(UUID.randomUUID(), accountId, 1, startMonth.atDay(1),
                RecurrenceType.INSTALLMENT, 1, null, null, null);
        when(recurrences.findAllForUpdate(accountId, RecurrenceStatus.ACTIVE)).thenReturn(List.of(recurrence));
        stubLinked(List.of());

        materializer.materialize(accountId);

        List<Transaction> saved = captureSaved(1);
        assertThat(saved.get(0).getExecutionDate()).isEqualTo(noonDate(startMonth.atDay(1)));
    }

    @Test
    void clampsMaterializationWindowToTwelveMonthsBack() {
        LocalDate created = currentMonth.minusMonths(20).atDay(1);
        Recurrence recurrence = recurrence(UUID.randomUUID(), accountId, 1, created,
                RecurrenceType.MONTH, null, null, null, null);
        when(recurrences.findAllForUpdate(accountId, RecurrenceStatus.ACTIVE)).thenReturn(List.of(recurrence));
        stubLinked(List.of());

        materializer.materialize(accountId);

        List<Transaction> saved = captureSaved(13);
        YearMonth windowStart = currentMonth.minusMonths(12);
        assertThat(saved.get(0).getExecutionDate()).isEqualTo(noonDate(windowStart.atDay(1)));
        assertThat(saved.get(12).getExecutionDate()).isEqualTo(noonDate(currentMonth.atDay(1)));
    }

    @Test
    void materializesCardRecurrenceAsCardTransaction() {
        CreditCard card = card();
        Recurrence recurrence = recurrence(UUID.randomUUID(), accountId, today.getDayOfMonth(), null,
                RecurrenceType.MONTH, null, null, card, category("Assinaturas"));
        when(recurrences.findAllForUpdate(accountId, RecurrenceStatus.ACTIVE)).thenReturn(List.of(recurrence));
        stubLinked(List.of());

        materializer.materialize(accountId);

        List<Transaction> saved = captureSaved(1);
        assertPendingTransaction(saved.get(0), recurrence, today, card);
        assertThat(saved.get(0).getEntryType()).isEqualTo(TransactionEntryType.CARD);
        assertThat(saved.get(0).getCreditCard()).isSameAs(card);
    }

    @Test
    void materializesRecurrenceWithoutCreatedDateStartingOnToday() {
        Recurrence recurrence = recurrence(UUID.randomUUID(), accountId, today.getDayOfMonth(), null,
                RecurrenceType.MONTH, null, null, null, category("Moradia"));
        when(recurrences.findAllForUpdate(accountId, RecurrenceStatus.ACTIVE)).thenReturn(List.of(recurrence));
        stubLinked(List.of());

        materializer.materialize(accountId);

        List<Transaction> saved = captureSaved(1);
        assertPendingTransaction(saved.get(0), recurrence, today, null);
        assertThat(saved.get(0).getEntryType()).isEqualTo(TransactionEntryType.NORMAL);
    }

    @Test
    void skipsRecurrencesFromOtherAccountsOrWithoutAccount() {
        Recurrence foreign = recurrence(UUID.randomUUID(), "OTHER", today.getDayOfMonth(), null,
                RecurrenceType.MONTH, null, null, null, null);
        Recurrence withoutAccount = recurrence(UUID.randomUUID(), null, today.getDayOfMonth(), null,
                RecurrenceType.MONTH, null, null, null, null);
        when(recurrences.findAllForUpdate(accountId, RecurrenceStatus.ACTIVE))
                .thenReturn(List.of(foreign, withoutAccount));
        stubLinked(List.of());

        materializer.materialize(accountId);

        verify(transactions, never()).save(any());
    }
}
