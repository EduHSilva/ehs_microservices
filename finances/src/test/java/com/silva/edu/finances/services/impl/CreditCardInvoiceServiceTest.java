package com.silva.edu.finances.services.impl;

import com.silva.edu.finances.domain.entities.CreditCard;
import com.silva.edu.finances.domain.entities.Transaction;
import com.silva.edu.finances.domain.enums.CardStatus;
import com.silva.edu.finances.domain.enums.InvoiceStatus;
import com.silva.edu.finances.domain.enums.TransactionEntryType;
import com.silva.edu.finances.domain.enums.TransactionStatus;
import com.silva.edu.finances.repositories.TransactionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreditCardInvoiceServiceTest {

    @Mock
    private TransactionRepository transactions;

    private final UUID owner = UUID.randomUUID();
    private final UUID cardId = UUID.randomUUID();

    private CreditCardInvoiceService service() {
        return new CreditCardInvoiceService(transactions);
    }

    private CreditCard card() {
        CreditCard card = new CreditCard();
        card.setId(cardId);
        card.setAccountId("ACC-1");
        card.setUserId(owner);
        card.setName("Cartão");
        card.setClosingDay(10);
        card.setDueDay(20);
        card.setStatus(CardStatus.ACTIVE);
        return card;
    }

    private Transaction purchase(LocalDate date, BigDecimal value, UUID userId, TransactionStatus status,
                                 CreditCard card) {
        Transaction transaction = new Transaction();
        transaction.setUserId(userId);
        transaction.setExecutionDate(CreditCardInvoiceCalculator.toDate(date));
        transaction.setValue(value);
        transaction.setStatus(status);
        transaction.setCreditCard(card);
        transaction.setEntryType(TransactionEntryType.CARD);
        return transaction;
    }

    private Transaction payment(LocalDate due, BigDecimal value, UUID userId, TransactionStatus status,
                                LocalDate executionDate, CreditCard card) {
        Transaction transaction = new Transaction();
        transaction.setUserId(userId);
        transaction.setInvoiceDueDate(CreditCardInvoiceCalculator.toDate(due));
        transaction.setValue(value);
        transaction.setStatus(status);
        transaction.setExecutionDate(executionDate == null ? null : CreditCardInvoiceCalculator.toDate(executionDate));
        transaction.setCreditCard(card);
        transaction.setEntryType(TransactionEntryType.INVOICE_PAYMENT);
        return transaction;
    }

    @Test
    void ledgerAggregatesPurchasesAndFiltersOutInvalidEntries() {
        CreditCard card = card();
        CreditCard otherCard = card();
        otherCard.setId(UUID.randomUUID());
        LocalDate until = LocalDate.of(2026, 3, 20);
        UUID otherUser = UUID.randomUUID();

        Transaction validMarch = purchase(LocalDate.of(2026, 3, 5), BigDecimal.valueOf(100), owner,
                TransactionStatus.OK, card);
        Transaction validOnClosing = purchase(LocalDate.of(2026, 3, 10), BigDecimal.valueOf(25), owner,
                TransactionStatus.OK, card);
        Transaction validNextCycle = purchase(LocalDate.of(2026, 3, 15), BigDecimal.valueOf(50), owner,
                TransactionStatus.OK, card);
        Transaction validLookbackEdge = purchase(LocalDate.of(2023, 3, 1), BigDecimal.valueOf(10), owner,
                TransactionStatus.OK, card);
        Transaction wrongUser = purchase(LocalDate.of(2026, 3, 5), BigDecimal.valueOf(999), otherUser,
                TransactionStatus.OK, card);
        Transaction nullDate = purchase(LocalDate.of(2026, 3, 5), BigDecimal.valueOf(999), owner,
                TransactionStatus.OK, card);
        nullDate.setExecutionDate(null);
        Transaction pending = purchase(LocalDate.of(2026, 3, 5), BigDecimal.valueOf(999), owner,
                TransactionStatus.PENDING, card);
        Transaction nullValue = purchase(LocalDate.of(2026, 3, 5), null, owner, TransactionStatus.OK, card);
        Transaction otherCardPurchase = purchase(LocalDate.of(2026, 3, 5), BigDecimal.valueOf(999), owner,
                TransactionStatus.OK, otherCard);
        Transaction noCard = purchase(LocalDate.of(2026, 3, 5), BigDecimal.valueOf(999), owner,
                TransactionStatus.OK, null);
        Transaction beforeLookback = purchase(LocalDate.of(2023, 2, 28), BigDecimal.valueOf(999), owner,
                TransactionStatus.OK, card);

        Transaction paymentMarch = payment(LocalDate.of(2026, 3, 20), BigDecimal.valueOf(30), owner,
                TransactionStatus.OK, LocalDate.of(2026, 3, 15), card);
        Transaction paymentApril = payment(LocalDate.of(2026, 4, 20), BigDecimal.valueOf(20), owner,
                TransactionStatus.OK, LocalDate.of(2026, 4, 10), card);
        Transaction paymentMay = payment(LocalDate.of(2026, 5, 20), BigDecimal.valueOf(5), owner,
                TransactionStatus.OK, LocalDate.of(2026, 5, 10), card);
        Transaction paymentWrongUser = payment(LocalDate.of(2026, 3, 20), BigDecimal.valueOf(999), otherUser,
                TransactionStatus.OK, LocalDate.of(2026, 3, 15), card);
        Transaction paymentWithoutDue = payment(LocalDate.of(2026, 3, 20), BigDecimal.valueOf(999), owner,
                TransactionStatus.OK, LocalDate.of(2026, 3, 15), card);
        paymentWithoutDue.setInvoiceDueDate(null);
        Transaction paymentPending = payment(LocalDate.of(2026, 3, 20), BigDecimal.valueOf(999), owner,
                TransactionStatus.PENDING, LocalDate.of(2026, 3, 15), card);
        Transaction paymentNullValue = payment(LocalDate.of(2026, 3, 20), null, owner,
                TransactionStatus.OK, LocalDate.of(2026, 3, 15), card);

        when(transactions.findCardPurchasesBefore("ACC-1",
                CreditCardInvoiceCalculator.toDate(until.plusDays(1))))
                .thenReturn(List.of(validMarch, validOnClosing, validNextCycle, validLookbackEdge, wrongUser,
                        nullDate, pending, nullValue, otherCardPurchase, noCard, beforeLookback));
        when(transactions.findInvoicePaymentsByCard(cardId))
                .thenReturn(List.of(paymentMarch, paymentApril, paymentMay, paymentWrongUser, paymentWithoutDue,
                        paymentPending, paymentNullValue));

        CreditCardInvoiceService.Ledger ledger = service().ledger(card, owner, until);

        assertThat(ledger.total(YearMonth.of(2026, 3))).isEqualByComparingTo(BigDecimal.valueOf(125));
        assertThat(ledger.total(YearMonth.of(2026, 4))).isEqualByComparingTo(BigDecimal.valueOf(50));
        assertThat(ledger.total(YearMonth.of(2023, 3))).isEqualByComparingTo(BigDecimal.TEN);
        assertThat(ledger.total(YearMonth.of(2027, 1))).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(ledger.paid(YearMonth.of(2026, 3))).isEqualByComparingTo(BigDecimal.valueOf(30));
        assertThat(ledger.paid(YearMonth.of(2026, 4))).isEqualByComparingTo(BigDecimal.valueOf(20));
        assertThat(ledger.paid(YearMonth.of(2026, 5))).isEqualByComparingTo(BigDecimal.valueOf(5));
        assertThat(ledger.paid(YearMonth.of(2026, 6))).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(ledger.months()).containsExactly(YearMonth.of(2023, 3), YearMonth.of(2026, 3),
                YearMonth.of(2026, 4), YearMonth.of(2026, 5));
        verify(transactions).findCardPurchasesBefore("ACC-1",
                CreditCardInvoiceCalculator.toDate(until.plusDays(1)));
    }

    @Test
    void paymentsFiltersByCycleAndSortsByExecutionDate() {
        CreditCard card = card();
        LocalDate due = LocalDate.of(2026, 3, 20);
        YearMonth month = YearMonth.of(2026, 3);

        Transaction later = payment(due, BigDecimal.TEN, owner, TransactionStatus.OK, LocalDate.of(2026, 3, 15), card);
        later.setId(UUID.randomUUID());
        Transaction earlier = payment(due, BigDecimal.ONE, owner, TransactionStatus.OK, LocalDate.of(2026, 3, 5), card);
        earlier.setId(UUID.randomUUID());
        Transaction middle = payment(due, BigDecimal.valueOf(2), owner, TransactionStatus.OK, LocalDate.of(2026, 3, 10), card);
        middle.setId(UUID.randomUUID());

        Transaction wrongCycle = payment(LocalDate.of(2026, 4, 20), BigDecimal.ONE, owner,
                TransactionStatus.OK, LocalDate.of(2026, 3, 1), card);
        Transaction wrongUser = payment(due, BigDecimal.ONE, UUID.randomUUID(), TransactionStatus.OK,
                LocalDate.of(2026, 3, 1), card);
        Transaction nullDue = payment(due, BigDecimal.ONE, owner, TransactionStatus.OK, LocalDate.of(2026, 3, 1), card);
        nullDue.setInvoiceDueDate(null);
        Transaction nullExecution = payment(due, BigDecimal.ONE, owner, TransactionStatus.OK, null, card);
        Transaction pending = payment(due, BigDecimal.ONE, owner, TransactionStatus.PENDING,
                LocalDate.of(2026, 3, 1), card);
        Transaction nullValue = payment(due, null, owner, TransactionStatus.OK, LocalDate.of(2026, 3, 1), card);

        when(transactions.findInvoicePaymentsByCard(cardId))
                .thenReturn(List.of(later, earlier, middle, wrongCycle, wrongUser, nullDue, nullExecution,
                        pending, nullValue));

        List<Transaction> result = service().payments(card, owner, month);

        assertThat(result).extracting(Transaction::getId)
                .containsExactly(earlier.getId(), middle.getId(), later.getId());
    }

    @Test
    void invoiceBuildsCycleAndAmountsFromLedger() {
        CreditCard card = card();
        CreditCardInvoiceService.Ledger ledger = new CreditCardInvoiceService.Ledger();
        when(transactions.findCardPurchasesBefore("ACC-1",
                CreditCardInvoiceCalculator.toDate(LocalDate.of(2026, 3, 21))))
                .thenReturn(List.of(purchase(LocalDate.of(2026, 3, 5), BigDecimal.valueOf(125), owner,
                        TransactionStatus.OK, card)));
        when(transactions.findInvoicePaymentsByCard(cardId))
                .thenReturn(List.of(payment(LocalDate.of(2026, 3, 20), BigDecimal.valueOf(30), owner,
                        TransactionStatus.OK, LocalDate.of(2026, 3, 15), card)));

        CreditCardInvoiceService svc = service();
        ledger = svc.ledger(card, owner, LocalDate.of(2026, 3, 20));
        CreditCardInvoiceService.Invoice invoice = svc.invoice(card, ledger, YearMonth.of(2026, 3));

        assertThat(invoice.card()).isSameAs(card);
        assertThat(invoice.invoiceMonth()).isEqualTo(YearMonth.of(2026, 3));
        assertThat(invoice.closingDate()).isEqualTo(LocalDate.of(2026, 3, 10));
        assertThat(invoice.dueDate()).isEqualTo(LocalDate.of(2026, 3, 20));
        assertThat(invoice.total()).isEqualByComparingTo(BigDecimal.valueOf(125));
        assertThat(invoice.paid()).isEqualByComparingTo(BigDecimal.valueOf(30));
        assertThat(invoice.remaining()).isEqualByComparingTo(BigDecimal.valueOf(95));
        assertThat(invoice.status()).isEqualTo(InvoiceStatus.PARTIAL);
        assertThat(invoice.hasOpenBalance()).isTrue();
    }

    @Test
    void invoiceAmountsHandleOpenPaidAndOverpaidStates() {
        CreditCard card = card();
        YearMonth month = YearMonth.of(2026, 3);
        LocalDate closing = LocalDate.of(2026, 3, 10);
        LocalDate due = LocalDate.of(2026, 3, 20);

        CreditCardInvoiceService.Invoice open = new CreditCardInvoiceService.Invoice(
                card, month, closing, due, BigDecimal.TEN, BigDecimal.ZERO);
        CreditCardInvoiceService.Invoice paid = new CreditCardInvoiceService.Invoice(
                card, month, closing, due, BigDecimal.TEN, BigDecimal.TEN);
        CreditCardInvoiceService.Invoice overpaid = new CreditCardInvoiceService.Invoice(
                card, month, closing, due, BigDecimal.TEN, BigDecimal.valueOf(15));
        CreditCardInvoiceService.Invoice empty = new CreditCardInvoiceService.Invoice(
                card, month, closing, due, null, null);

        assertThat(open.status()).isEqualTo(InvoiceStatus.OPEN);
        assertThat(open.remaining()).isEqualByComparingTo(BigDecimal.TEN);
        assertThat(open.hasOpenBalance()).isTrue();
        assertThat(paid.status()).isEqualTo(InvoiceStatus.PAID);
        assertThat(paid.remaining()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(paid.hasOpenBalance()).isFalse();
        assertThat(overpaid.status()).isEqualTo(InvoiceStatus.PAID);
        assertThat(overpaid.remaining()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(overpaid.hasOpenBalance()).isFalse();
        assertThat(empty.total()).isNull();
        assertThat(empty.status()).isEqualTo(InvoiceStatus.OPEN);
        assertThat(empty.remaining()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(empty.hasOpenBalance()).isFalse();
    }

    @Test
    void invoiceForCycleWithDueDayBeforeClosingUsesPreviousMonthClosing() {
        CreditCard card = card();
        card.setClosingDay(25);
        card.setDueDay(5);
        CreditCardInvoiceService.Ledger ledger = new CreditCardInvoiceService.Ledger();

        CreditCardInvoiceService.Invoice invoice = service().invoice(card, ledger, YearMonth.of(2026, 4));

        assertThat(invoice.closingDate()).isEqualTo(LocalDate.of(2026, 3, 25));
        assertThat(invoice.dueDate()).isEqualTo(LocalDate.of(2026, 4, 5));
    }

    @Test
    void invoicesAreSortedByDueDateDescending() {
        CreditCard card = card();
        LocalDate until = LocalDate.of(2026, 3, 20);
        when(transactions.findCardPurchasesBefore("ACC-1",
                CreditCardInvoiceCalculator.toDate(until.plusDays(1))))
                .thenReturn(List.of(
                        purchase(LocalDate.of(2026, 3, 5), BigDecimal.valueOf(100), owner, TransactionStatus.OK, card),
                        purchase(LocalDate.of(2026, 3, 15), BigDecimal.valueOf(50), owner, TransactionStatus.OK, card)));
        when(transactions.findInvoicePaymentsByCard(cardId))
                .thenReturn(List.of(payment(LocalDate.of(2026, 5, 20), BigDecimal.TEN, owner,
                        TransactionStatus.OK, LocalDate.of(2026, 5, 10), card)));

        List<CreditCardInvoiceService.Invoice> invoices = service().invoices(card, owner, until);

        assertThat(invoices).extracting(CreditCardInvoiceService.Invoice::invoiceMonth)
                .containsExactly(YearMonth.of(2026, 5), YearMonth.of(2026, 4), YearMonth.of(2026, 3));
        assertThat(invoices.get(0).total()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(invoices.get(0).paid()).isEqualByComparingTo(BigDecimal.TEN);
        assertThat(invoices.get(1).total()).isEqualByComparingTo(BigDecimal.valueOf(50));
        assertThat(invoices.get(2).total()).isEqualByComparingTo(BigDecimal.valueOf(100));
    }

    @Test
    void openTotalAndOpenInvoicesOnlyCountInvoicesWithRemainingBalance() {
        CreditCard card = card();
        LocalDate until = LocalDate.of(2026, 4, 20);
        when(transactions.findCardPurchasesBefore("ACC-1",
                CreditCardInvoiceCalculator.toDate(until.plusDays(1))))
                .thenReturn(List.of(
                        purchase(LocalDate.of(2026, 3, 5), BigDecimal.valueOf(100), owner, TransactionStatus.OK, card),
                        purchase(LocalDate.of(2026, 3, 15), BigDecimal.valueOf(80), owner, TransactionStatus.OK, card)));
        when(transactions.findInvoicePaymentsByCard(cardId))
                .thenReturn(List.of(
                        payment(LocalDate.of(2026, 3, 20), BigDecimal.valueOf(40), owner,
                                TransactionStatus.OK, LocalDate.of(2026, 3, 15), card),
                        payment(LocalDate.of(2026, 4, 20), BigDecimal.valueOf(80), owner,
                                TransactionStatus.OK, LocalDate.of(2026, 4, 15), card)));

        CreditCardInvoiceService svc = service();

        assertThat(svc.openTotal(card, owner, until)).isEqualByComparingTo(BigDecimal.valueOf(60));
        List<CreditCardInvoiceService.Invoice> open = svc.openInvoices(card, owner, until);
        assertThat(open).hasSize(1);
        assertThat(open.get(0).invoiceMonth()).isEqualTo(YearMonth.of(2026, 3));
        assertThat(open.get(0).remaining()).isEqualByComparingTo(BigDecimal.valueOf(60));
    }

    @Test
    void openTotalIsZeroWhenThereAreNoInvoices() {
        CreditCard card = card();
        LocalDate until = LocalDate.of(2026, 3, 20);
        when(transactions.findCardPurchasesBefore("ACC-1",
                CreditCardInvoiceCalculator.toDate(until.plusDays(1)))).thenReturn(List.of());
        when(transactions.findInvoicePaymentsByCard(cardId)).thenReturn(List.of());

        assertThat(service().openTotal(card, owner, until)).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(service().openInvoices(card, owner, until)).isEmpty();
    }
}
