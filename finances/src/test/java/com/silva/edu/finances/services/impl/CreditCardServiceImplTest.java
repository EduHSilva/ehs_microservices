package com.silva.edu.finances.services.impl;

import com.silva.edu.finances.domain.dtos.request.AddCreditCardRequest;
import com.silva.edu.finances.domain.dtos.request.InvoicePaymentRequest;
import com.silva.edu.finances.domain.dtos.request.UpdateCreditCardRequest;
import com.silva.edu.finances.domain.dtos.response.CreditCardInvoiceResponse;
import com.silva.edu.finances.domain.dtos.response.CreditCardResponse;
import com.silva.edu.finances.domain.entities.CreditCard;
import com.silva.edu.finances.domain.entities.Transaction;
import com.silva.edu.finances.domain.enums.CardStatus;
import com.silva.edu.finances.domain.enums.RecurrenceStatus;
import com.silva.edu.finances.domain.enums.TransactionEntryType;
import com.silva.edu.finances.domain.enums.TransactionStatus;
import com.silva.edu.finances.infra.exceptions.CustomExceptions;
import com.silva.edu.finances.infra.plan.FinancesPlanGate;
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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreditCardServiceImplTest {

    @Mock
    private CreditCardRepository cards;

    @Mock
    private TransactionRepository transactions;

    @Mock
    private RecurrenceRepository recurrences;

    @Mock
    private FinanceAccountService accounts;

    @Mock
    private CreditCardInvoiceService invoices;

    @Mock
    private FinancesPlanGate planGate;

    private CreditCardServiceImpl service;

    private final UUID cardId = UUID.randomUUID();
    private final UUID owner = UUID.randomUUID();
    private final String accountId = "ACC-1";
    private CreditCard card;

    @BeforeEach
    void setUp() {
        service = new CreditCardServiceImpl(cards, transactions, recurrences, accounts, invoices, planGate);
        card = newCard(cardId, accountId, "Cartão");
    }

    private CreditCard newCard(UUID id, String account, String name) {
        CreditCard value = new CreditCard();
        value.setId(id);
        value.setAccountId(account);
        value.setUserId(owner);
        value.setName(name);
        value.setCardLimit(BigDecimal.valueOf(1000));
        value.setClosingDay(10);
        value.setDueDay(20);
        value.setStatus(CardStatus.ACTIVE);
        return value;
    }

    private CreditCardInvoiceService.Invoice invoice(UUID forCardId, YearMonth month, BigDecimal total,
                                                     BigDecimal paid) {
        CreditCard cardForInvoice = cardId.equals(forCardId) ? card : newCard(forCardId, accountId, "Outro");
        CreditCardInvoiceCalculator.Cycle cycle = CreditCardInvoiceCalculator.cycleOfInvoiceMonth(
                month, cardForInvoice.getClosingDay(), cardForInvoice.getDueDay());
        return new CreditCardInvoiceService.Invoice(cardForInvoice, month, cycle.closingDate(), cycle.dueDate(),
                total, paid);
    }

    private Transaction paymentTransaction(UUID id, TransactionEntryType entryType, CreditCard txCard,
                                           LocalDate due) {
        Transaction payment = new Transaction();
        payment.setId(id);
        payment.setUserId(owner);
        payment.setAccountId(accountId);
        payment.setValue(BigDecimal.valueOf(40));
        payment.setEntryType(entryType);
        payment.setCreditCard(txCard);
        payment.setInvoiceDueDate(due == null ? null : CreditCardInvoiceCalculator.toDate(due));
        payment.setExecutionDate(CreditCardInvoiceCalculator.toDate(LocalDate.of(2026, 11, 5)));
        payment.setStatus(TransactionStatus.OK);
        return payment;
    }

    private void stubCardAndOwner() {
        when(cards.findById(cardId)).thenReturn(Optional.of(card));
        when(accounts.ownerOf(accountId)).thenReturn(owner);
    }

    @Test
    void listMapsActiveCardsWithOpenInvoiceTotals() {
        CreditCard second = newCard(UUID.randomUUID(), accountId, "Sem status");
        second.setStatus(null);
        when(accounts.ownerOf(accountId)).thenReturn(owner);
        when(cards.findAllByAccountIdAndStatus(accountId, CardStatus.ACTIVE)).thenReturn(List.of(card, second));
        when(invoices.openTotal(eq(card), eq(owner), any(LocalDate.class))).thenReturn(BigDecimal.valueOf(100));
        when(invoices.openTotal(eq(second), eq(owner), any(LocalDate.class))).thenReturn(BigDecimal.ZERO);

        List<CreditCardResponse> result = service.list(accountId);

        verify(accounts).requireAccess(accountId);
        assertThat(result).hasSize(2);
        assertThat(result.get(0).id()).isEqualTo(cardId);
        assertThat(result.get(0).name()).isEqualTo("Cartão");
        assertThat(result.get(0).openInvoiceTotal()).isEqualByComparingTo(BigDecimal.valueOf(100));
        assertThat(result.get(0).status()).isEqualTo("ACTIVE");
        assertThat(result.get(1).status()).isEqualTo("ACTIVE");
        assertThat(result.get(1).openInvoiceTotal()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void getReturnsCardWithOwnerScope() {
        when(cards.findById(cardId)).thenReturn(Optional.of(card));
        when(accounts.ownerOf(accountId)).thenReturn(owner);
        when(invoices.openTotal(eq(card), eq(owner), any(LocalDate.class))).thenReturn(BigDecimal.valueOf(50));

        CreditCardResponse response = service.get(cardId);

        assertThat(response.id()).isEqualTo(cardId);
        assertThat(response.accountId()).isEqualTo(accountId);
        assertThat(response.cardLimit()).isEqualByComparingTo(BigDecimal.valueOf(1000));
        assertThat(response.closingDay()).isEqualTo(10);
        assertThat(response.dueDay()).isEqualTo(20);
        assertThat(response.openInvoiceTotal()).isEqualByComparingTo(BigDecimal.valueOf(50));
    }

    @Test
    void requireCardRejectsMissingCardOrAccountWithoutAccess() {
        when(cards.findById(cardId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.get(cardId))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("CreditCard não encontrado: " + cardId);

        when(cards.findById(cardId)).thenReturn(Optional.of(card));
        doThrow(new CustomExceptions.ForbiddenException("No access")).when(accounts).requireAccess(accountId);
        assertThatThrownBy(() -> service.get(cardId))
                .isInstanceOf(CustomExceptions.ForbiddenException.class)
                .hasMessage("No access");
    }

    @Test
    void createChecksOwnerPlanUsingOnlyActiveCardsAndBlocksBeforeSave() {
        CardStatus wantedStatus = CardStatus.ACTIVE;
        CreditCard active = newCard(UUID.randomUUID(), accountId, "Ativo");
        when(accounts.ownerOf(accountId)).thenReturn(owner);
        when(cards.findAllByAccountIdAndStatus(accountId, wantedStatus)).thenReturn(List.of(active));
        doThrow(new CustomExceptions.PlanLimitExceededException(
                FinancesPlanGate.LIMIT_CARDS_PER_ACCOUNT, 1, 1L, "blocked"))
                .when(planGate).requireCardCreation(owner, 1L);

        assertThatThrownBy(() -> service.create(new AddCreditCardRequest(accountId, "Novo",
                BigDecimal.TEN, 10, 20, BigDecimal.TEN)))
                .isInstanceOf(CustomExceptions.PlanLimitExceededException.class)
                .hasMessage("blocked");

        verify(cards).findAllByAccountIdAndStatus(accountId, wantedStatus);
        verify(planGate).requireCardCreation(owner, 1L);
        verify(cards, never()).save(any());
        verify(transactions, never()).save(any());
    }

    @Test
    void createWithNoActiveCardsUsesZeroCurrentForOwnerPlan() {
        when(accounts.ownerOf(accountId)).thenReturn(owner);
        when(cards.findAllByAccountIdAndStatus(accountId, CardStatus.ACTIVE)).thenReturn(List.of());
        when(cards.save(any(CreditCard.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(invoices.openTotal(any(CreditCard.class), eq(owner), any(LocalDate.class))).thenReturn(BigDecimal.ZERO);

        service.create(new AddCreditCardRequest(accountId, "Cartão", BigDecimal.TEN, 10, 20, null));

        verify(planGate).requireCardCreation(owner, 0L);
        verify(cards).save(any(CreditCard.class));
    }

    @Test
    void createRequiresAccountId() {
        AddCreditCardRequest base = new AddCreditCardRequest(" ", "Cartão", BigDecimal.TEN, 10, 20, null);

        assertThatThrownBy(() -> service.create(new AddCreditCardRequest(null, "Cartão",
                BigDecimal.TEN, 10, 20, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("accountId is required");
        assertThatThrownBy(() -> service.create(base))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("accountId is required");

        verifyNoInteractions(cards, accounts, transactions);
    }

    @Test
    void createValidatesCardFields() {
        assertThatThrownBy(() -> service.create(new AddCreditCardRequest(accountId, " ", BigDecimal.TEN, 10, 20, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Card name is required");
        assertThatThrownBy(() -> service.create(new AddCreditCardRequest(accountId, "Cartão", BigDecimal.TEN, 0, 20, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("closingDay must be between 1 and 31");
        assertThatThrownBy(() -> service.create(new AddCreditCardRequest(accountId, "Cartão", BigDecimal.TEN, 32, 20, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("closingDay must be between 1 and 31");
        assertThatThrownBy(() -> service.create(new AddCreditCardRequest(accountId, "Cartão", BigDecimal.TEN, 10, 0, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("dueDay must be between 1 and 31");
        assertThatThrownBy(() -> service.create(new AddCreditCardRequest(accountId, "Cartão", BigDecimal.TEN, 10, 32, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("dueDay must be between 1 and 31");
        assertThatThrownBy(() -> service.create(new AddCreditCardRequest(accountId, "Cartão",
                BigDecimal.valueOf(-1), 10, 20, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("cardLimit cannot be negative");

        verify(accounts, never()).ownerOf(anyString());
        verifyNoInteractions(cards, transactions);
    }

    @Test
    void createTrimsFieldsAndPersistsActiveCardWithoutInitialBalance() {
        when(accounts.ownerOf(accountId)).thenReturn(owner);
        when(cards.save(any(CreditCard.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(invoices.openTotal(any(CreditCard.class), eq(owner), any(LocalDate.class))).thenReturn(BigDecimal.ZERO);

        CreditCardResponse response = service.create(new AddCreditCardRequest(" ACC-1 ", "  Meu cartão  ",
                BigDecimal.valueOf(2000), 10, 20, null));

        ArgumentCaptor<CreditCard> captor = ArgumentCaptor.forClass(CreditCard.class);
        verify(cards).save(captor.capture());
        CreditCard saved = captor.getValue();
        assertThat(saved.getAccountId()).isEqualTo(accountId);
        assertThat(saved.getUserId()).isEqualTo(owner);
        assertThat(saved.getName()).isEqualTo("Meu cartão");
        assertThat(saved.getCardLimit()).isEqualByComparingTo(BigDecimal.valueOf(2000));
        assertThat(saved.getClosingDay()).isEqualTo(10);
        assertThat(saved.getDueDay()).isEqualTo(20);
        assertThat(saved.getStatus()).isEqualTo(CardStatus.ACTIVE);
        verify(transactions, never()).save(any());
        assertThat(response.name()).isEqualTo("Meu cartão");
        assertThat(response.status()).isEqualTo("ACTIVE");
    }

    @Test
    void createWithZeroInitialBalanceDoesNotCreateTransaction() {
        when(accounts.ownerOf(accountId)).thenReturn(owner);
        when(cards.save(any(CreditCard.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(invoices.openTotal(any(CreditCard.class), eq(owner), any(LocalDate.class))).thenReturn(BigDecimal.ZERO);

        service.create(new AddCreditCardRequest(accountId, "Cartão", BigDecimal.TEN, 10, 20, BigDecimal.ZERO));

        verify(cards).save(any(CreditCard.class));
        verify(transactions, never()).save(any());
    }

    @Test
    void createWithInitialBalanceRecordsConfirmedCardPurchaseForToday() {
        when(accounts.ownerOf(accountId)).thenReturn(owner);
        when(cards.save(any(CreditCard.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(invoices.openTotal(any(CreditCard.class), eq(owner), any(LocalDate.class)))
                .thenReturn(BigDecimal.valueOf(150));

        CreditCardResponse response = service.create(new AddCreditCardRequest(accountId, "Cartão",
                BigDecimal.TEN, 10, 20, BigDecimal.valueOf(150)));

        ArgumentCaptor<CreditCard> cardCaptor = ArgumentCaptor.forClass(CreditCard.class);
        verify(cards).save(cardCaptor.capture());
        ArgumentCaptor<Transaction> txCaptor = ArgumentCaptor.forClass(Transaction.class);
        verify(transactions).save(txCaptor.capture());
        Transaction purchase = txCaptor.getValue();
        assertThat(purchase.getUserId()).isEqualTo(owner);
        assertThat(purchase.getAccountId()).isEqualTo(accountId);
        assertThat(purchase.getTitle()).isEqualTo("Saldo inicial do cartão");
        assertThat(purchase.getValue()).isEqualByComparingTo(BigDecimal.valueOf(150));
        assertThat(purchase.isIncome()).isFalse();
        assertThat(purchase.getCategory()).isNull();
        assertThat(purchase.getCreditCard()).isSameAs(cardCaptor.getValue());
        assertThat(purchase.getEntryType()).isEqualTo(TransactionEntryType.CARD);
        assertThat(purchase.getStatus()).isEqualTo(TransactionStatus.OK);
        assertThat(CreditCardInvoiceCalculator.toLocalDate(purchase.getExecutionDate()))
                .isEqualTo(LocalDate.now(ZoneOffset.UTC));
        assertThat(response.openInvoiceTotal()).isEqualByComparingTo(BigDecimal.valueOf(150));
    }

    @Test
    void updateWithoutCycleChangeUpdatesFields() {
        stubCardAndOwner();
        when(cards.save(card)).thenReturn(card);
        when(invoices.openTotal(eq(card), eq(owner), any(LocalDate.class))).thenReturn(BigDecimal.ZERO);

        CreditCardResponse response = service.update(cardId,
                new UpdateCreditCardRequest("  Novo nome  ", BigDecimal.valueOf(3000), 10, 20));

        verify(transactions, never()).countActiveInvoicePayments(any());
        assertThat(card.getName()).isEqualTo("Novo nome");
        assertThat(card.getCardLimit()).isEqualByComparingTo(BigDecimal.valueOf(3000));
        assertThat(response.name()).isEqualTo("Novo nome");
        verify(cards).save(card);
    }

    @Test
    void updateBlocksCycleChangeWhenCardHasInvoicePayments() {
        when(cards.findById(cardId)).thenReturn(Optional.of(card));
        when(transactions.countActiveInvoicePayments(cardId)).thenReturn(1L);

        assertThatThrownBy(() -> service.update(cardId,
                new UpdateCreditCardRequest("Cartão", BigDecimal.TEN, 11, 20)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Cannot change closing/due day of a card that already has invoice payments");

        verify(cards, never()).save(any());
        verify(accounts, never()).ownerOf(anyString());
    }

    @Test
    void updateAllowsCycleChangeWithoutInvoicePayments() {
        stubCardAndOwner();
        when(transactions.countActiveInvoicePayments(cardId)).thenReturn(0L);
        when(cards.save(card)).thenReturn(card);
        when(invoices.openTotal(eq(card), eq(owner), any(LocalDate.class))).thenReturn(BigDecimal.ZERO);

        service.update(cardId, new UpdateCreditCardRequest("Cartão", BigDecimal.TEN, 5, 15));

        assertThat(card.getClosingDay()).isEqualTo(5);
        assertThat(card.getDueDay()).isEqualTo(15);
        verify(cards).save(card);
    }

    @Test
    void updateValidatesFields() {
        when(cards.findById(cardId)).thenReturn(Optional.of(card));

        assertThatThrownBy(() -> service.update(cardId, new UpdateCreditCardRequest(" ", BigDecimal.TEN, 10, 20)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Card name is required");
        assertThatThrownBy(() -> service.update(cardId, new UpdateCreditCardRequest("Cartão",
                BigDecimal.valueOf(-5), 10, 20)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("cardLimit cannot be negative");

        verify(cards, never()).save(any());
    }

    @Test
    void deleteBlocksWhenLinkedToActiveRecurrence() {
        when(cards.findById(cardId)).thenReturn(Optional.of(card));
        when(recurrences.existsByCreditCardIdAndStatus(cardId, RecurrenceStatus.ACTIVE)).thenReturn(true);

        assertThatThrownBy(() -> service.delete(cardId))
                .isInstanceOf(CustomExceptions.ConflictException.class)
                .hasMessage("This card is linked to active recurrences. Remove or unlink them before deleting the card");

        verify(cards, never()).delete(any());
        verifyNoInteractions(invoices);
    }

    @Test
    void deleteBlocksWhenInvoiceHasOpenBalance() {
        when(cards.findById(cardId)).thenReturn(Optional.of(card));
        when(recurrences.existsByCreditCardIdAndStatus(cardId, RecurrenceStatus.ACTIVE)).thenReturn(false);
        when(accounts.ownerOf(accountId)).thenReturn(owner);
        when(invoices.invoices(eq(card), eq(owner), any(LocalDate.class)))
                .thenReturn(List.of(invoice(cardId, YearMonth.of(2026, 11), BigDecimal.valueOf(100), BigDecimal.ZERO)));

        assertThatThrownBy(() -> service.delete(cardId))
                .isInstanceOf(CustomExceptions.ConflictException.class)
                .hasMessage("Cannot delete a card with open invoices (2026-11)");

        verify(cards, never()).delete(any());
    }

    @Test
    void deleteRemovesCardWhenAllInvoicesAreSettled() {
        when(cards.findById(cardId)).thenReturn(Optional.of(card));
        when(recurrences.existsByCreditCardIdAndStatus(cardId, RecurrenceStatus.ACTIVE)).thenReturn(false);
        when(accounts.ownerOf(accountId)).thenReturn(owner);
        when(invoices.invoices(eq(card), eq(owner), any(LocalDate.class))).thenReturn(List.of(
                invoice(cardId, YearMonth.of(2026, 10), BigDecimal.valueOf(100), BigDecimal.valueOf(100))));

        service.delete(cardId);

        assertThat(card.getStatus()).isEqualTo(CardStatus.DELETED);
        verify(cards).save(card);
        verify(cards, never()).delete(any());
    }

    @Test
    void invoicesMapsInvoiceAndPayments() {
        when(cards.findById(cardId)).thenReturn(Optional.of(card));
        when(accounts.ownerOf(accountId)).thenReturn(owner);
        YearMonth november = YearMonth.of(2026, 11);
        YearMonth october = YearMonth.of(2026, 10);
        when(invoices.invoices(eq(card), eq(owner), any(LocalDate.class))).thenReturn(List.of(
                invoice(cardId, november, BigDecimal.valueOf(100), BigDecimal.valueOf(40)),
                invoice(cardId, october, BigDecimal.valueOf(80), BigDecimal.valueOf(80))));
        UUID paymentId = UUID.randomUUID();
        Transaction payment = paymentTransaction(paymentId, TransactionEntryType.INVOICE_PAYMENT, card,
                LocalDate.of(2026, 11, 20));
        when(invoices.payments(card, owner, november)).thenReturn(List.of(payment));
        when(invoices.payments(card, owner, october)).thenReturn(List.of());

        List<CreditCardInvoiceResponse> result = service.invoices(cardId);

        assertThat(result).hasSize(2);
        CreditCardInvoiceResponse first = result.get(0);
        assertThat(first.cardId()).isEqualTo(cardId);
        assertThat(first.invoiceMonth()).isEqualTo("2026-11");
        assertThat(first.closingDate()).isEqualTo(CreditCardInvoiceCalculator.cycleOfInvoiceMonth(
                november, 10, 20).closingDate());
        assertThat(first.dueDate()).isEqualTo(LocalDate.of(2026, 11, 20));
        assertThat(first.total()).isEqualByComparingTo(BigDecimal.valueOf(100));
        assertThat(first.paid()).isEqualByComparingTo(BigDecimal.valueOf(40));
        assertThat(first.remaining()).isEqualByComparingTo(BigDecimal.valueOf(60));
        assertThat(first.status()).isEqualTo("PARTIAL");
        assertThat(first.payments()).hasSize(1);
        assertThat(first.payments().get(0).id()).isEqualTo(paymentId);
        assertThat(first.payments().get(0).transactionId()).isEqualTo(paymentId);
        assertThat(first.payments().get(0).invoiceMonth()).isEqualTo("2026-11");
        assertThat(first.payments().get(0).value()).isEqualByComparingTo(BigDecimal.valueOf(40));
        assertThat(first.payments().get(0).date()).isEqualTo(LocalDate.of(2026, 11, 5));

        CreditCardInvoiceResponse second = result.get(1);
        assertThat(second.invoiceMonth()).isEqualTo("2026-10");
        assertThat(second.remaining()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(second.status()).isEqualTo("PAID");
        assertThat(second.payments()).isEmpty();
    }

    @Test
    void payInvoiceRejectsMissingCardAndInvalidMonth() {
        when(cards.findById(cardId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.payInvoice(cardId, "2026-11",
                new InvoicePaymentRequest(BigDecimal.TEN, LocalDate.of(2026, 11, 5))))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("CreditCard não encontrado: " + cardId);

        when(cards.findById(cardId)).thenReturn(Optional.of(card));
        assertThatThrownBy(() -> service.payInvoice(cardId, "2026-13",
                new InvoicePaymentRequest(BigDecimal.TEN, LocalDate.of(2026, 11, 5))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("invoiceMonth must be formatted as yyyy-MM");
        assertThatThrownBy(() -> service.payInvoice(cardId, null,
                new InvoicePaymentRequest(BigDecimal.TEN, LocalDate.of(2026, 11, 5))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("invoiceMonth must be formatted as yyyy-MM");

        verify(accounts, never()).ownerOf(anyString());
        verifyNoInteractions(invoices);
    }

    @Test
    void payInvoiceRejectsInvalidValueAndMissingDate() {
        stubCardAndOwner();

        assertThatThrownBy(() -> service.payInvoice(cardId, "2026-11",
                new InvoicePaymentRequest(null, LocalDate.of(2026, 11, 5))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Payment value must be greater than zero");
        assertThatThrownBy(() -> service.payInvoice(cardId, "2026-11",
                new InvoicePaymentRequest(BigDecimal.ZERO, LocalDate.of(2026, 11, 5))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Payment value must be greater than zero");
        assertThatThrownBy(() -> service.payInvoice(cardId, "2026-11",
                new InvoicePaymentRequest(BigDecimal.valueOf(-1), LocalDate.of(2026, 11, 5))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Payment value must be greater than zero");
        assertThatThrownBy(() -> service.payInvoice(cardId, "2026-11",
                new InvoicePaymentRequest(BigDecimal.TEN, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Payment date is required");

        verifyNoInteractions(invoices, transactions);
        verify(cards, never()).save(any());
    }

    @Test
    void payInvoiceRejectsFuturePaymentDate() {
        stubCardAndOwner();
        LocalDate futureDate = LocalDate.now(ZoneOffset.UTC).plusDays(1);

        assertThatThrownBy(() -> service.payInvoice(cardId, "2026-11",
                new InvoicePaymentRequest(BigDecimal.TEN, futureDate)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Payment date cannot be in the future");

        verifyNoInteractions(invoices, transactions);
        verify(cards, never()).save(any());
    }

    @Test
    void payInvoiceRejectsPendingCardPurchasesInCycle() {
        stubCardAndOwner();
        YearMonth month = YearMonth.of(2026, 11);
        LocalDate paymentDate = LocalDate.of(2026, 11, 5);
        CreditCardInvoiceService.Ledger ledger = new CreditCardInvoiceService.Ledger();
        when(invoices.ledger(eq(card), eq(owner), any(LocalDate.class))).thenReturn(ledger);
        when(invoices.invoice(card, ledger, month))
                .thenReturn(invoice(cardId, month, BigDecimal.valueOf(100), BigDecimal.ZERO));
        CreditCardInvoiceCalculator.Cycle cycle = CreditCardInvoiceCalculator.cycleOfInvoiceMonth(month, 10, 20);
        when(transactions.findPendingCardPurchasesBetween(cardId,
                CreditCardInvoiceCalculator.toDate(cycle.previousClosingDate().plusDays(1)),
                CreditCardInvoiceCalculator.toDate(cycle.closingDate().plusDays(1))))
                .thenReturn(List.of(new Transaction()));

        assertThatThrownBy(() -> service.payInvoice(cardId, "2026-11",
                new InvoicePaymentRequest(BigDecimal.valueOf(10), paymentDate)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Cannot pay an invoice with pending card purchases in its cycle");

        verify(transactions, never()).save(any());
    }

    @Test
    void payInvoiceRejectsInvoiceWithoutOpenBalance() {
        stubCardAndOwner();
        YearMonth month = YearMonth.of(2026, 11);
        LocalDate paymentDate = LocalDate.of(2026, 11, 5);
        CreditCardInvoiceService.Ledger ledger = new CreditCardInvoiceService.Ledger();
        when(invoices.ledger(eq(card), eq(owner), any(LocalDate.class))).thenReturn(ledger);
        when(invoices.invoice(card, ledger, month))
                .thenReturn(invoice(cardId, month, BigDecimal.valueOf(100), BigDecimal.valueOf(100)));
        CreditCardInvoiceCalculator.Cycle cycle = CreditCardInvoiceCalculator.cycleOfInvoiceMonth(month, 10, 20);
        when(transactions.findPendingCardPurchasesBetween(cardId,
                CreditCardInvoiceCalculator.toDate(cycle.previousClosingDate().plusDays(1)),
                CreditCardInvoiceCalculator.toDate(cycle.closingDate().plusDays(1))))
                .thenReturn(List.of());

        assertThatThrownBy(() -> service.payInvoice(cardId, "2026-11",
                new InvoicePaymentRequest(BigDecimal.valueOf(10), paymentDate)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invoice has no open balance");

        verify(transactions, never()).save(any());
    }

    @Test
    void payInvoiceRejectsValueAboveRemaining() {
        stubCardAndOwner();
        YearMonth month = YearMonth.of(2026, 11);
        LocalDate paymentDate = LocalDate.of(2026, 11, 5);
        CreditCardInvoiceService.Ledger ledger = new CreditCardInvoiceService.Ledger();
        when(invoices.ledger(eq(card), eq(owner), any(LocalDate.class))).thenReturn(ledger);
        when(invoices.invoice(card, ledger, month))
                .thenReturn(invoice(cardId, month, BigDecimal.valueOf(100), BigDecimal.ZERO));
        CreditCardInvoiceCalculator.Cycle cycle = CreditCardInvoiceCalculator.cycleOfInvoiceMonth(month, 10, 20);
        when(transactions.findPendingCardPurchasesBetween(cardId,
                CreditCardInvoiceCalculator.toDate(cycle.previousClosingDate().plusDays(1)),
                CreditCardInvoiceCalculator.toDate(cycle.closingDate().plusDays(1))))
                .thenReturn(List.of());

        assertThatThrownBy(() -> service.payInvoice(cardId, "2026-11",
                new InvoicePaymentRequest(BigDecimal.valueOf(150), paymentDate)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Payment value exceeds the invoice remaining amount");

        verify(transactions, never()).save(any());
    }

    @Test
    void payInvoicePersistsPaymentAndReturnsUpdatedInvoice() {
        stubCardAndOwner();
        YearMonth month = YearMonth.of(2026, 11);
        LocalDate paymentDate = LocalDate.of(2026, 11, 5);
        CreditCardInvoiceService.Ledger ledger = new CreditCardInvoiceService.Ledger();
        CreditCardInvoiceService.Invoice openInvoice = invoice(cardId, month,
                BigDecimal.valueOf(100), BigDecimal.ZERO);
        when(invoices.ledger(eq(card), eq(owner), any(LocalDate.class))).thenReturn(ledger);
        when(invoices.invoice(card, ledger, month)).thenReturn(openInvoice);
        CreditCardInvoiceCalculator.Cycle cycle = CreditCardInvoiceCalculator.cycleOfInvoiceMonth(month, 10, 20);
        when(transactions.findPendingCardPurchasesBetween(cardId,
                CreditCardInvoiceCalculator.toDate(cycle.previousClosingDate().plusDays(1)),
                CreditCardInvoiceCalculator.toDate(cycle.closingDate().plusDays(1))))
                .thenReturn(List.of());
        when(invoices.payments(card, owner, month)).thenReturn(List.of());

        CreditCardInvoiceResponse response = service.payInvoice(cardId, "2026-11",
                new InvoicePaymentRequest(BigDecimal.valueOf(60), paymentDate));

        ArgumentCaptor<Transaction> captor = ArgumentCaptor.forClass(Transaction.class);
        verify(transactions).save(captor.capture());
        Transaction payment = captor.getValue();
        assertThat(payment.getUserId()).isEqualTo(owner);
        assertThat(payment.getAccountId()).isEqualTo(accountId);
        assertThat(payment.getTitle()).isEqualTo("Pagamento fatura Cartão 2026-11");
        assertThat(payment.getValue()).isEqualByComparingTo(BigDecimal.valueOf(60));
        assertThat(payment.isIncome()).isFalse();
        assertThat(payment.getCategory()).isNull();
        assertThat(payment.getCreditCard()).isSameAs(card);
        assertThat(payment.getEntryType()).isEqualTo(TransactionEntryType.INVOICE_PAYMENT);
        assertThat(payment.getStatus()).isEqualTo(TransactionStatus.OK);
        assertThat(CreditCardInvoiceCalculator.toLocalDate(payment.getInvoiceDueDate()))
                .isEqualTo(openInvoice.dueDate());
        assertThat(CreditCardInvoiceCalculator.toLocalDate(payment.getExecutionDate())).isEqualTo(paymentDate);

        assertThat(response.cardId()).isEqualTo(cardId);
        assertThat(response.invoiceMonth()).isEqualTo("2026-11");
        assertThat(response.total()).isEqualByComparingTo(BigDecimal.valueOf(100));
        assertThat(response.paid()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(response.remaining()).isEqualByComparingTo(BigDecimal.valueOf(100));
        assertThat(response.status()).isEqualTo("OPEN");
        assertThat(response.payments()).isEmpty();
    }

    @Test
    void payInvoiceAllowsPayingExactRemainingAmount() {
        stubCardAndOwner();
        YearMonth month = YearMonth.of(2026, 11);
        LocalDate paymentDate = LocalDate.of(2026, 11, 5);
        CreditCardInvoiceService.Ledger ledger = new CreditCardInvoiceService.Ledger();
        CreditCardInvoiceService.Invoice openInvoice = invoice(cardId, month,
                BigDecimal.valueOf(100), BigDecimal.valueOf(40));
        when(invoices.ledger(eq(card), eq(owner), any(LocalDate.class))).thenReturn(ledger);
        when(invoices.invoice(card, ledger, month)).thenReturn(openInvoice);
        CreditCardInvoiceCalculator.Cycle cycle = CreditCardInvoiceCalculator.cycleOfInvoiceMonth(month, 10, 20);
        when(transactions.findPendingCardPurchasesBetween(cardId,
                CreditCardInvoiceCalculator.toDate(cycle.previousClosingDate().plusDays(1)),
                CreditCardInvoiceCalculator.toDate(cycle.closingDate().plusDays(1))))
                .thenReturn(List.of());
        when(invoices.payments(card, owner, month)).thenReturn(List.of());

        service.payInvoice(cardId, "2026-11", new InvoicePaymentRequest(BigDecimal.valueOf(60), paymentDate));

        ArgumentCaptor<Transaction> captor = ArgumentCaptor.forClass(Transaction.class);
        verify(transactions).save(captor.capture());
        assertThat(captor.getValue().getValue()).isEqualByComparingTo(BigDecimal.valueOf(60));
    }

    @Test
    void deletePaymentRejectsMissingTransaction() {
        stubCardAndOwner();
        UUID paymentId = UUID.randomUUID();
        when(transactions.findById(paymentId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.deletePayment(cardId, "2026-11", paymentId))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("Transaction não encontrado: " + paymentId);

        verify(transactions, never()).delete(any());
    }

    @Test
    void deletePaymentRejectsTransactionThatIsNotCardPayment() {
        stubCardAndOwner();
        UUID paymentId = UUID.randomUUID();
        CreditCard otherCard = newCard(UUID.randomUUID(), accountId, "Outro");

        when(transactions.findById(paymentId)).thenReturn(Optional.of(
                paymentTransaction(paymentId, TransactionEntryType.NORMAL, card, LocalDate.of(2026, 11, 20))));
        assertThatThrownBy(() -> service.deletePayment(cardId, "2026-11", paymentId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Transaction is not a payment of this card");

        when(transactions.findById(paymentId)).thenReturn(Optional.of(
                paymentTransaction(paymentId, TransactionEntryType.INVOICE_PAYMENT, null, LocalDate.of(2026, 11, 20))));
        assertThatThrownBy(() -> service.deletePayment(cardId, "2026-11", paymentId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Transaction is not a payment of this card");

        when(transactions.findById(paymentId)).thenReturn(Optional.of(
                paymentTransaction(paymentId, TransactionEntryType.INVOICE_PAYMENT, otherCard, LocalDate.of(2026, 11, 20))));
        assertThatThrownBy(() -> service.deletePayment(cardId, "2026-11", paymentId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Transaction is not a payment of this card");

        verify(transactions, never()).delete(any());
    }

    @Test
    void deletePaymentRejectsPaymentWithoutDueDateOrFromAnotherInvoice() {
        stubCardAndOwner();
        UUID paymentId = UUID.randomUUID();

        when(transactions.findById(paymentId)).thenReturn(Optional.of(
                paymentTransaction(paymentId, TransactionEntryType.INVOICE_PAYMENT, card, null)));
        assertThatThrownBy(() -> service.deletePayment(cardId, "2026-11", paymentId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Payment does not belong to the informed invoice");

        when(transactions.findById(paymentId)).thenReturn(Optional.of(
                paymentTransaction(paymentId, TransactionEntryType.INVOICE_PAYMENT, card, LocalDate.of(2026, 10, 20))));
        assertThatThrownBy(() -> service.deletePayment(cardId, "2026-11", paymentId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Payment does not belong to the informed invoice");

        verify(transactions, never()).delete(any());
    }

    @Test
    void deletePaymentDeletesMatchingPaymentAndReturnsInvoice() {
        stubCardAndOwner();
        UUID paymentId = UUID.randomUUID();
        Transaction payment = paymentTransaction(paymentId, TransactionEntryType.INVOICE_PAYMENT, card,
                LocalDate.of(2026, 11, 20));
        when(transactions.findById(paymentId)).thenReturn(Optional.of(payment));
        YearMonth month = YearMonth.of(2026, 11);
        CreditCardInvoiceService.Ledger ledger = new CreditCardInvoiceService.Ledger();
        when(invoices.ledger(eq(card), eq(owner), any(LocalDate.class))).thenReturn(ledger);
        when(invoices.invoice(card, ledger, month))
                .thenReturn(invoice(cardId, month, BigDecimal.valueOf(100), BigDecimal.ZERO));
        when(invoices.payments(card, owner, month)).thenReturn(List.of());

        CreditCardInvoiceResponse response = service.deletePayment(cardId, "2026-11", paymentId);

        verify(transactions).delete(payment);
        assertThat(response.invoiceMonth()).isEqualTo("2026-11");
        assertThat(response.remaining()).isEqualByComparingTo(BigDecimal.valueOf(100));
    }

    @Test
    void deletePaymentRejectsInvalidMonthFormat() {
        when(cards.findById(cardId)).thenReturn(Optional.of(card));
        assertThatThrownBy(() -> service.deletePayment(cardId, "bad", UUID.randomUUID()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("invoiceMonth must be formatted as yyyy-MM");

        verify(accounts, never()).ownerOf(anyString());
        verifyNoInteractions(transactions);
    }
}
