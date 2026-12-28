package com.silva.edu.finances.services.impl;

import com.silva.edu.finances.domain.dtos.request.AddTransactionRequestDTO;
import com.silva.edu.finances.domain.dtos.request.UpdateTransactionRequestDTO;
import com.silva.edu.finances.domain.entities.Category;
import com.silva.edu.finances.domain.entities.CreditCard;
import com.silva.edu.finances.domain.entities.Recurrence;
import com.silva.edu.finances.domain.entities.Transaction;
import com.silva.edu.finances.domain.enums.RecurrenceStatus;
import com.silva.edu.finances.domain.enums.RecurrenceType;
import com.silva.edu.finances.domain.enums.TransactionEntryType;
import com.silva.edu.finances.domain.enums.TransactionStatus;
import com.silva.edu.finances.repositories.CreditCardRepository;
import com.silva.edu.finances.repositories.RecurrenceRepository;
import com.silva.edu.finances.repositories.TransactionRepository;
import com.silva.edu.finances.services.CategoryService;
import com.silva.edu.finances.services.FinanceAccountService;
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
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransactionServiceImplTest {
    @Mock private TransactionRepository repository;
    @Mock private CategoryService categoryService;
    @Mock private RecurrenceRepository recurrenceRepository;
    @Mock private FinanceAccountService accountService;
    @Mock private CreditCardRepository creditCardRepository;
    @Mock private CreditCardInvoiceService invoiceService;
    @InjectMocks private TransactionServiceImpl service;

    private final UUID transactionId = UUID.randomUUID();

    @Test
    void updateChangesCategoryOfAlreadyCategorizedTransaction() {
        Transaction transaction = transaction();
        transaction.setCategory(category(false, "Antiga"));
        Category newCategory = category(true, "Salário");
        when(repository.findById(transactionId)).thenReturn(Optional.of(transaction));
        when(categoryService.requireAccessible(newCategory.getId())).thenReturn(newCategory);
        when(repository.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        service.update(transactionId, request(newCategory.getId(), true));

        assertThat(transaction.getCategory()).isEqualTo(newCategory);
        assertThat(transaction.isIncome()).isTrue();
        verify(repository).save(transaction);
    }

    @Test
    void updateSyncsRecurrenceAndPendingOccurrences() {
        Transaction transaction = transaction();
        transaction.setCategory(category(false, "Antiga"));
        Recurrence recurrence = new Recurrence();
        recurrence.setId(UUID.randomUUID());
        recurrence.setUserId(UUID.randomUUID());
        transaction.setRecurrence(recurrence);
        Transaction pending = new Transaction();
        pending.setId(UUID.randomUUID());
        pending.setStatus(TransactionStatus.PENDING);
        Category newCategory = category(false, "Nova");
        when(repository.findById(transactionId)).thenReturn(Optional.of(transaction));
        when(categoryService.requireAccessible(newCategory.getId())).thenReturn(newCategory);
        when(repository.findAllByRecurrenceIdAndUserIdAndStatus(
                recurrence.getId(), recurrence.getUserId(), TransactionStatus.PENDING)).thenReturn(List.of(transaction, pending));
        when(repository.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        service.update(transactionId, request(newCategory.getId(), false));

        assertThat(recurrence.getCategory()).isEqualTo(newCategory);
        assertThat(recurrence.isIncome()).isFalse();
        assertThat(pending.getCategory()).isSameAs(newCategory);
        assertThat(pending.isIncome()).isFalse();
        verify(recurrenceRepository).save(recurrence);
        verify(repository).saveAll(List.of(pending));
    }

    @Test
    void updateRejectsCategoryWithWrongDirection() {
        Transaction transaction = transaction();
        Category category = category(false, "Mercado");
        when(repository.findById(transactionId)).thenReturn(Optional.of(transaction));
        when(categoryService.requireAccessible(category.getId())).thenReturn(category);

        assertThatThrownBy(() -> service.update(transactionId, request(category.getId(), true)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void findAllOrdersByExecutionDateDescending() {
        when(repository.findAllByAccountId(eq("ACC"), any())).thenReturn(org.springframework.data.domain.Page.empty());

        service.findAll(0, 20, "ACC");

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findAllByAccountId(eq("ACC"), captor.capture());
        assertThat(captor.getValue().getSort().getOrderFor("executionDate").getDirection())
                .isEqualTo(org.springframework.data.domain.Sort.Direction.DESC);
    }

    @Test
    void updateRejectsTransferAndInvoicePayment() {
        for (TransactionEntryType type : new TransactionEntryType[]{TransactionEntryType.TRANSFER,
                TransactionEntryType.INVOICE_PAYMENT}) {
            Transaction transaction = transaction();
            transaction.setEntryType(type);
            when(repository.findById(transactionId)).thenReturn(Optional.of(transaction));

            assertThatThrownBy(() -> service.update(transactionId, request(null, false)))
                    .isInstanceOf(IllegalArgumentException.class);

            reset(repository);
        }
    }

    @Test
    void updateRejectsEditingCardPurchaseOfFullyPaidInvoice() {
        Transaction transaction = transaction();
        CreditCard card = new CreditCard();
        card.setId(UUID.randomUUID());
        card.setAccountId("ACC");
        card.setClosingDay(10);
        card.setDueDay(20);
        transaction.setCreditCard(card);
        transaction.setEntryType(TransactionEntryType.CARD);
        transaction.setExecutionDate(new Date());
        transaction.setStatus(TransactionStatus.OK);
        when(repository.findById(transactionId)).thenReturn(Optional.of(transaction));
        when(accountService.ownerOf("ACC")).thenReturn(UUID.randomUUID());
        CreditCardInvoiceService.Ledger ledger = new CreditCardInvoiceService.Ledger();
        when(invoiceService.ledger(any(CreditCard.class), any(), any())).thenReturn(ledger);
        when(invoiceService.invoice(any(CreditCard.class), any(CreditCardInvoiceService.Ledger.class), any()))
                .thenReturn(new CreditCardInvoiceService.Invoice(card, java.time.YearMonth.of(2026, 11),
                        java.time.LocalDate.of(2026, 11, 10), java.time.LocalDate.of(2026, 11, 20),
                        BigDecimal.TEN, BigDecimal.TEN));

        assertThatThrownBy(() -> service.update(transactionId, request(null, false)))
                .isInstanceOf(IllegalArgumentException.class);
        verify(repository, never()).save(any(Transaction.class));
    }

    @Test
    void saveRejectsDeletedStatus() {
        AddTransactionRequestDTO request = new AddTransactionRequestDTO(false, BigDecimal.TEN, null,
                "Aluguel", null, new Date(), "ACC", TransactionStatus.DELETED, null);

        assertThatThrownBy(() -> service.save(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Transactions cannot be created as DELETED");

        verifyNoInteractions(accountService, categoryService, recurrenceRepository, creditCardRepository);
        verify(repository, never()).save(any(Transaction.class));
    }

    @Test
    void saveUsesDefaultAccountAndPersistsNormalTransaction() {
        UUID owner = UUID.randomUUID();
        Category category = category(false, "Mercado");
        Date executionDate = Date.from(LocalDate.of(2026, 11, 5).atStartOfDay(ZoneOffset.UTC).toInstant());
        when(accountService.getOrCreatePersonalDefault()).thenReturn("ACC-DEFAULT");
        when(accountService.ownerOf("ACC-DEFAULT")).thenReturn(owner);
        when(categoryService.requireAccessible(category.getId())).thenReturn(category);

        var response = service.save(new AddTransactionRequestDTO(false, BigDecimal.valueOf(50),
                category.getId(), "Mercado", null, executionDate, "   ", null, null));

        verify(accountService).requireAccess("ACC-DEFAULT");
        ArgumentCaptor<Transaction> captor = ArgumentCaptor.forClass(Transaction.class);
        verify(repository).save(captor.capture());
        Transaction saved = captor.getValue();
        assertThat(saved.getAccountId()).isEqualTo("ACC-DEFAULT");
        assertThat(saved.getUserId()).isEqualTo(owner);
        assertThat(saved.getEntryType()).isEqualTo(TransactionEntryType.NORMAL);
        assertThat(saved.getStatus()).isEqualTo(TransactionStatus.OK);
        assertThat(saved.getCategory()).isSameAs(category);
        assertThat(saved.getRecurrence()).isNull();
        assertThat(saved.getCreditCard()).isNull();
        assertThat(saved.isIncome()).isFalse();
        assertThat(saved.getTitle()).isEqualTo("Mercado");
        assertThat(saved.getValue()).isEqualByComparingTo(BigDecimal.valueOf(50));
        assertThat(saved.getExecutionDate()).isEqualTo(executionDate);
        assertThat(response.getAccountId()).isEqualTo("ACC-DEFAULT");
        assertThat(response.getEntryType()).isEqualTo("NORMAL");
        assertThat(response.getCategory()).isEqualTo("Mercado");
        assertThat(response.getCategoryID()).isEqualTo(category.getId());
        assertThat(response.getStatus()).isEqualTo(TransactionStatus.OK);
        assertThat(response.isIncome()).isFalse();
        assertThat(response.getValue()).isEqualByComparingTo(BigDecimal.valueOf(50));
    }

    @Test
    void saveRejectsCategoryDirectionMismatch() {
        Category income = category(true, "Salário");
        Category expense = category(false, "Mercado");
        when(categoryService.requireAccessible(income.getId())).thenReturn(income);
        when(categoryService.requireAccessible(expense.getId())).thenReturn(expense);

        assertThatThrownBy(() -> service.save(new AddTransactionRequestDTO(false, BigDecimal.TEN,
                income.getId(), "Aluguel", null, new Date(), "ACC", null, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Expense transactions require an expense category");
        assertThatThrownBy(() -> service.save(new AddTransactionRequestDTO(true, BigDecimal.TEN,
                expense.getId(), "Bônus", null, new Date(), "ACC", null, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Income transactions require an income category");

        verifyNoInteractions(recurrenceRepository, creditCardRepository);
        verify(repository, never()).save(any(Transaction.class));
    }

    @Test
    void saveRejectsRecurrenceNotFoundOrFromAnotherAccount() {
        UUID recurrenceId = UUID.randomUUID();
        Recurrence recurrence = new Recurrence();
        recurrence.setId(recurrenceId);
        recurrence.setAccountId("OTHER");
        when(recurrenceRepository.findById(recurrenceId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.save(new AddTransactionRequestDTO(false, BigDecimal.TEN,
                null, "Aluguel", recurrenceId, new Date(), "ACC", null, null)))
                .isInstanceOf(com.silva.edu.finances.infra.exceptions.CustomExceptions.EntityNotFoundException.class)
                .hasMessage("Recurrence não encontrado: " + recurrenceId);

        when(recurrenceRepository.findById(recurrenceId)).thenReturn(Optional.of(recurrence));
        assertThatThrownBy(() -> service.save(new AddTransactionRequestDTO(false, BigDecimal.TEN,
                null, "Aluguel", recurrenceId, new Date(), "ACC", null, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Recurrence does not belong to the informed account");

        verify(repository, never()).save(any(Transaction.class));
    }

    @Test
    void saveRejectsCardForIncomeOrInvalidCard() {
        UUID cardId = UUID.randomUUID();
        assertThatThrownBy(() -> service.save(new AddTransactionRequestDTO(true, BigDecimal.TEN,
                null, "Compra", null, new Date(), "ACC", null, cardId)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Card purchases must be expenses");
        verifyNoInteractions(creditCardRepository);

        when(creditCardRepository.findById(cardId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.save(new AddTransactionRequestDTO(false, BigDecimal.TEN,
                null, "Compra", null, new Date(), "ACC", null, cardId)))
                .isInstanceOf(com.silva.edu.finances.infra.exceptions.CustomExceptions.EntityNotFoundException.class)
                .hasMessage("CreditCard não encontrado: " + cardId);

        CreditCard foreignCard = card("OTHER");
        when(creditCardRepository.findById(cardId)).thenReturn(Optional.of(foreignCard));
        assertThatThrownBy(() -> service.save(new AddTransactionRequestDTO(false, BigDecimal.TEN,
                null, "Compra", null, new Date(), "ACC", null, cardId)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Credit card does not belong to the informed account");

        verify(repository, never()).save(any(Transaction.class));
    }

    @Test
    void saveWithCardMarksCardEntryTypeAndUsesTrimmedAccount() {
        UUID owner = UUID.randomUUID();
        UUID cardId = UUID.randomUUID();
        CreditCard card = card("ACC");
        card.setId(cardId);
        card.setName("Cartão");
        when(creditCardRepository.findById(cardId)).thenReturn(Optional.of(card));
        when(accountService.ownerOf("ACC")).thenReturn(owner);

        var response = service.save(new AddTransactionRequestDTO(false, BigDecimal.valueOf(50),
                null, "Compra", null, new Date(), " ACC ", null, cardId));

        verify(accountService, times(2)).requireAccess("ACC");
        ArgumentCaptor<Transaction> captor = ArgumentCaptor.forClass(Transaction.class);
        verify(repository).save(captor.capture());
        Transaction saved = captor.getValue();
        assertThat(saved.getAccountId()).isEqualTo("ACC");
        assertThat(saved.getUserId()).isEqualTo(owner);
        assertThat(saved.getEntryType()).isEqualTo(TransactionEntryType.CARD);
        assertThat(saved.getCreditCard()).isSameAs(card);
        assertThat(saved.isIncome()).isFalse();
        assertThat(saved.getStatus()).isEqualTo(TransactionStatus.OK);
        assertThat(response.getEntryType()).isEqualTo("CARD");
        assertThat(response.getCreditCardId()).isEqualTo(cardId);
        assertThat(response.getCreditCardName()).isEqualTo("Cartão");
    }

    @Test
    void saveLinksRecurrenceWhenItBelongsToAccount() {
        UUID recurrenceId = UUID.randomUUID();
        Recurrence recurrence = new Recurrence();
        recurrence.setId(recurrenceId);
        recurrence.setAccountId("ACC");
        recurrence.setTitle("Recorrência");
        when(recurrenceRepository.findById(recurrenceId)).thenReturn(Optional.of(recurrence));

        var response = service.save(new AddTransactionRequestDTO(false, BigDecimal.TEN,
                null, "Aluguel", recurrenceId, new Date(), "ACC", null, null));

        ArgumentCaptor<Transaction> captor = ArgumentCaptor.forClass(Transaction.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().getRecurrence()).isSameAs(recurrence);
        assertThat(captor.getValue().getEntryType()).isEqualTo(TransactionEntryType.NORMAL);
        assertThat(response.getRecurrence()).isEqualTo("Recorrência");
    }

    @Test
    void deleteRejectsTransferAndInvoicePayment() {
        for (TransactionEntryType type : new TransactionEntryType[]{TransactionEntryType.TRANSFER,
                TransactionEntryType.INVOICE_PAYMENT}) {
            Transaction transaction = transaction();
            transaction.setEntryType(type);
            when(repository.findById(transactionId)).thenReturn(Optional.of(transaction));

            assertThatThrownBy(() -> service.delete(transactionId))
                    .isInstanceOf(IllegalArgumentException.class);

            verify(repository, never()).delete(any(Transaction.class));
            reset(repository);
        }
    }

    @Test
    void deleteRejectsCardPurchaseOfPaidInvoice() {
        Transaction transaction = cardTransaction();
        when(repository.findById(transactionId)).thenReturn(Optional.of(transaction));
        stubInvoice(transaction.getCreditCard(), BigDecimal.TEN, BigDecimal.TEN);

        assertThatThrownBy(() -> service.delete(transactionId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Card purchases of a paid invoice cannot be changed while the payment exists");

        verify(repository, never()).delete(any(Transaction.class));
    }

    @Test
    void deleteRejectsWhenCycleTotalFallsBelowPaidAmount() {
        Transaction transaction = cardTransaction();
        transaction.setValue(BigDecimal.valueOf(70));
        when(repository.findById(transactionId)).thenReturn(Optional.of(transaction));
        stubInvoice(transaction.getCreditCard(), BigDecimal.valueOf(100), BigDecimal.valueOf(40));

        assertThatThrownBy(() -> service.delete(transactionId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Cycle total cannot be lower than the amount already paid");

        verify(repository, never()).delete(any(Transaction.class));
    }

    @Test
    void deleteAllowsPartialPaidCycleWhenTotalStaysAbovePaid() {
        Transaction transaction = cardTransaction();
        transaction.setValue(BigDecimal.valueOf(20));
        when(repository.findById(transactionId)).thenReturn(Optional.of(transaction));
        stubInvoice(transaction.getCreditCard(), BigDecimal.valueOf(100), BigDecimal.valueOf(40));

        service.delete(transactionId);

        verify(repository).delete(transaction);
    }

    @Test
    void findAllWithoutAccountUsesAccessibleAccountsAndMapsCounterpart() {
        UUID transferId = UUID.randomUUID();
        UUID firstLegId = UUID.randomUUID();
        UUID secondLegId = UUID.randomUUID();
        Transaction firstLeg = transferLeg(firstLegId, "ACC1", transferId);
        Transaction secondLeg = transferLeg(secondLegId, "ACC2", transferId);
        when(accountService.accessibleAccountIds()).thenReturn(List.of("ACC1", "ACC2"));
        when(repository.findAllByAccountIdIn(eq(List.of("ACC1", "ACC2")), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(firstLeg)));
        when(repository.findByTransferId(transferId)).thenReturn(List.of(firstLeg, secondLeg));

        var result = service.findAll(0, 10, "   ");

        verify(accountService, never()).requireAccess(any());
        assertThat(result.getContent()).hasSize(1);
        assertThat(result.getContent().get(0).getCounterpartAccountId()).isEqualTo("ACC2");
        assertThat(result.getContent().get(0).getAccountId()).isEqualTo("ACC1");
        assertThat(result.getContent().get(0).getEntryType()).isEqualTo("TRANSFER");
    }

    @Test
    void findAllLeavesCounterpartNullForUnpairedTransfer() {
        UUID transferId = UUID.randomUUID();
        Transaction leg = transferLeg(UUID.randomUUID(), "ACC1", transferId);
        when(accountService.accessibleAccountIds()).thenReturn(List.of("ACC1"));
        when(repository.findAllByAccountIdIn(eq(List.of("ACC1")), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(leg)));
        when(repository.findByTransferId(transferId)).thenReturn(List.of(leg));

        var result = service.findAll(0, 10, null);

        assertThat(result.getContent()).hasSize(1);
        assertThat(result.getContent().get(0).getCounterpartAccountId()).isNull();
    }

    @Test
    void findByIdResolvesCounterpartForTransfer() {
        UUID transferId = UUID.randomUUID();
        UUID firstLegId = UUID.randomUUID();
        Transaction leg = transferLeg(firstLegId, "ACC1", transferId);
        Transaction otherLeg = transferLeg(UUID.randomUUID(), "ACC2", transferId);
        when(repository.findById(firstLegId)).thenReturn(Optional.of(leg));
        when(repository.findByTransferId(transferId)).thenReturn(List.of(leg, otherLeg));

        var response = service.findById(firstLegId);

        verify(accountService).requireAccess("ACC1");
        assertThat(response.getCounterpartAccountId()).isEqualTo("ACC2");
        assertThat(response.getTransferId()).isEqualTo(transferId);
    }

    @Test
    void findByIdMapsLegacyTransactionWhenVisible() {
        UUID owner = UUID.randomUUID();
        Transaction transaction = transaction();
        transaction.setAccountId(null);
        transaction.setUserId(owner);
        when(repository.findById(transactionId)).thenReturn(Optional.of(transaction));
        when(accountService.visibleUserIds()).thenReturn(Set.of(owner));

        var response = service.findById(transactionId);

        assertThat(response.getId()).isEqualTo(transactionId);
        assertThat(response.getTitle()).isEqualTo("Aluguel");
        assertThat(response.getAccountId()).isNull();
        verify(accountService, never()).requireAccess(any());
    }

    @Test
    void findByIdRejectsLegacyTransactionNotVisible() {
        Transaction transaction = transaction();
        transaction.setAccountId(null);
        transaction.setUserId(UUID.randomUUID());
        when(repository.findById(transactionId)).thenReturn(Optional.of(transaction));
        when(accountService.visibleUserIds()).thenReturn(Set.of(UUID.randomUUID()));

        assertThatThrownBy(() -> service.findById(transactionId))
                .isInstanceOf(com.silva.edu.finances.infra.exceptions.CustomExceptions.EntityNotFoundException.class)
                .hasMessage("Transaction não encontrado: " + transactionId);

        verify(accountService, never()).requireAccess(any());
    }

    @Test
    void updateRejectsDeletedStatus() {
        Transaction transaction = transaction();
        when(repository.findById(transactionId)).thenReturn(Optional.of(transaction));

        assertThatThrownBy(() -> service.update(transactionId, new UpdateTransactionRequestDTO(
                BigDecimal.TEN, "Aluguel", null, null, null, TransactionStatus.DELETED, null, false)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Use the delete endpoint to remove a transaction");

        verify(repository, never()).save(any(Transaction.class));
        verifyNoInteractions(invoiceService);
    }

    @Test
    void updateClearsCreditCardAndReturnsNormalEntryType() {
        Transaction transaction = cardTransaction();
        when(repository.findById(transactionId)).thenReturn(Optional.of(transaction));
        stubInvoice(transaction.getCreditCard(), BigDecimal.TEN, BigDecimal.ZERO);
        when(repository.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        var response = service.update(transactionId, new UpdateTransactionRequestDTO(
                BigDecimal.TEN, "Aluguel", null, null, null, null, null, true));

        assertThat(transaction.getCreditCard()).isNull();
        assertThat(transaction.getEntryType()).isEqualTo(TransactionEntryType.NORMAL);
        assertThat(response.getEntryType()).isEqualTo("NORMAL");
        assertThat(response.getCreditCardId()).isNull();
        assertThat(response.getCreditCardName()).isNull();
        verify(repository).save(transaction);
    }

    @Test
    void updateClearingCardOnPaidInvoiceIsRejected() {
        Transaction transaction = cardTransaction();
        when(repository.findById(transactionId)).thenReturn(Optional.of(transaction));
        stubInvoice(transaction.getCreditCard(), BigDecimal.TEN, BigDecimal.TEN);

        assertThatThrownBy(() -> service.update(transactionId, new UpdateTransactionRequestDTO(
                BigDecimal.TEN, "Aluguel", null, null, null, null, null, true)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Card purchases of a paid invoice cannot be changed while the payment exists");

        verify(repository, never()).save(any(Transaction.class));
    }

    @Test
    void updateAssignsCardAndForcesCardEntryType() {
        Transaction transaction = transaction();
        UUID cardId = UUID.randomUUID();
        CreditCard card = card("ACC");
        card.setId(cardId);
        card.setName("Cartão");
        when(repository.findById(transactionId)).thenReturn(Optional.of(transaction));
        when(creditCardRepository.findById(cardId)).thenReturn(Optional.of(card));
        when(repository.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        var response = service.update(transactionId, new UpdateTransactionRequestDTO(
                BigDecimal.TEN, "Aluguel", null, null, null, null, cardId, false));

        verify(accountService, times(2)).requireAccess("ACC");
        assertThat(transaction.getCreditCard()).isSameAs(card);
        assertThat(transaction.getEntryType()).isEqualTo(TransactionEntryType.CARD);
        assertThat(transaction.isIncome()).isFalse();
        assertThat(response.getEntryType()).isEqualTo("CARD");
        assertThat(response.getCreditCardId()).isEqualTo(cardId);
        assertThat(response.getCreditCardName()).isEqualTo("Cartão");
        assertThat(response.isIncome()).isFalse();
    }

    @Test
    void updateCardPurchaseWithExpenseCategoryKeepsExpenseDirection() {
        Transaction transaction = cardTransaction();
        Category expense = category(false, "Mercado");
        when(repository.findById(transactionId)).thenReturn(Optional.of(transaction));
        stubInvoice(transaction.getCreditCard(), BigDecimal.TEN, BigDecimal.ZERO);
        when(categoryService.requireAccessible(expense.getId())).thenReturn(expense);
        when(repository.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        var response = service.update(transactionId, new UpdateTransactionRequestDTO(
                BigDecimal.TEN, "Mercado", null, expense.getId(), false, null, null, false));

        assertThat(transaction.getCategory()).isSameAs(expense);
        assertThat(transaction.isIncome()).isFalse();
        assertThat(transaction.getEntryType()).isEqualTo(TransactionEntryType.CARD);
        assertThat(response.getCategory()).isEqualTo("Mercado");
        assertThat(response.isIncome()).isFalse();
        assertThat(response.getEntryType()).isEqualTo("CARD");
    }

    @Test
    void updateMarksPendingTransactionAsOkAndChangesExecutionDate() {
        Transaction transaction = transaction();
        Date newDate = Date.from(LocalDate.of(2026, 12, 1).atStartOfDay(ZoneOffset.UTC).toInstant());
        when(repository.findById(transactionId)).thenReturn(Optional.of(transaction));
        when(repository.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        var response = service.update(transactionId, new UpdateTransactionRequestDTO(
                BigDecimal.TEN, "Aluguel", newDate, null, null, TransactionStatus.OK, null, false));

        assertThat(transaction.getStatus()).isEqualTo(TransactionStatus.OK);
        assertThat(transaction.getExecutionDate()).isEqualTo(newDate);
        assertThat(response.getStatus()).isEqualTo(TransactionStatus.OK);
        assertThat(response.getExecutionDate()).isEqualTo(newDate);
        verify(repository).save(transaction);
    }

    @Test
    void confirmRejectsNonPendingOrNonPositiveValue() {
        Transaction transaction = transaction();
        transaction.setStatus(TransactionStatus.OK);
        when(repository.findById(transactionId)).thenReturn(Optional.of(transaction));

        assertThatThrownBy(() -> service.confirm(transactionId, BigDecimal.TEN))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Only pending transactions can be confirmed");

        transaction.setStatus(TransactionStatus.PENDING);
        assertThatThrownBy(() -> service.confirm(transactionId, BigDecimal.ZERO))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Transaction value must be greater than zero");
        assertThatThrownBy(() -> service.confirm(transactionId, BigDecimal.valueOf(-1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Transaction value must be greater than zero");

        verify(repository, never()).save(any(Transaction.class));
        verifyNoInteractions(recurrenceRepository);
    }

    @Test
    void confirmMarksPendingTransactionAsOk() {
        Transaction transaction = transaction();
        when(repository.findById(transactionId)).thenReturn(Optional.of(transaction));
        when(repository.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        var response = service.confirm(transactionId, BigDecimal.valueOf(25));

        assertThat(transaction.getValue()).isEqualByComparingTo(BigDecimal.valueOf(25));
        assertThat(transaction.getStatus()).isEqualTo(TransactionStatus.OK);
        assertThat(response.getValue()).isEqualByComparingTo(BigDecimal.valueOf(25));
        assertThat(response.getStatus()).isEqualTo(TransactionStatus.OK);
        verifyNoInteractions(recurrenceRepository);
    }

    @Test
    void confirmInstallmentFinishesAndMarksRecurrencePayed() {
        Transaction transaction = transaction();
        Recurrence recurrence = new Recurrence();
        recurrence.setId(UUID.randomUUID());
        recurrence.setType(RecurrenceType.INSTALLMENT);
        recurrence.setInstallments(2);
        recurrence.setPayed(1);
        recurrence.setStatus(RecurrenceStatus.ACTIVE);
        transaction.setRecurrence(recurrence);
        when(repository.findById(transactionId)).thenReturn(Optional.of(transaction));
        when(repository.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        var response = service.confirm(transactionId, null);

        assertThat(transaction.getValue()).isEqualByComparingTo(BigDecimal.TEN);
        assertThat(transaction.getStatus()).isEqualTo(TransactionStatus.OK);
        assertThat(recurrence.getPayed()).isEqualTo(2);
        assertThat(recurrence.getStatus()).isEqualTo(RecurrenceStatus.PAYED);
        assertThat(response.getStatus()).isEqualTo(TransactionStatus.OK);
        verify(recurrenceRepository).save(recurrence);
    }

    @Test
    void confirmInstallmentIncrementsWhenStillOpen() {
        Transaction transaction = transaction();
        Recurrence recurrence = new Recurrence();
        recurrence.setId(UUID.randomUUID());
        recurrence.setType(RecurrenceType.INSTALLMENT);
        recurrence.setInstallments(3);
        recurrence.setPayed(null);
        recurrence.setStatus(RecurrenceStatus.ACTIVE);
        transaction.setRecurrence(recurrence);
        when(repository.findById(transactionId)).thenReturn(Optional.of(transaction));
        when(repository.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        service.confirm(transactionId, null);

        assertThat(recurrence.getPayed()).isEqualTo(1);
        assertThat(recurrence.getStatus()).isEqualTo(RecurrenceStatus.ACTIVE);
        verify(recurrenceRepository).save(recurrence);
    }

    private CreditCard card(String accountId) {
        CreditCard card = new CreditCard();
        card.setId(UUID.randomUUID());
        card.setAccountId(accountId);
        card.setName("Cartão");
        card.setClosingDay(10);
        card.setDueDay(20);
        return card;
    }

    private Transaction cardTransaction() {
        Transaction transaction = transaction();
        transaction.setCreditCard(card("ACC"));
        transaction.setEntryType(TransactionEntryType.CARD);
        transaction.setExecutionDate(Date.from(LocalDate.of(2026, 11, 5)
                .atStartOfDay(ZoneOffset.UTC).toInstant()));
        return transaction;
    }

    private Transaction transferLeg(UUID id, String accountId, UUID transferId) {
        Transaction leg = transaction();
        leg.setId(id);
        leg.setAccountId(accountId);
        leg.setTransferId(transferId);
        leg.setEntryType(TransactionEntryType.TRANSFER);
        return leg;
    }

    private void stubInvoice(CreditCard card, BigDecimal total, BigDecimal paid) {
        when(accountService.ownerOf("ACC")).thenReturn(UUID.randomUUID());
        when(invoiceService.ledger(any(CreditCard.class), any(), any()))
                .thenReturn(new CreditCardInvoiceService.Ledger());
        when(invoiceService.invoice(any(CreditCard.class), any(CreditCardInvoiceService.Ledger.class), any()))
                .thenReturn(new CreditCardInvoiceService.Invoice(card, YearMonth.of(2026, 11),
                        LocalDate.of(2026, 11, 10), LocalDate.of(2026, 11, 20), total, paid));
    }

    private Transaction transaction() {
        Transaction transaction = new Transaction();
        transaction.setId(transactionId);
        transaction.setAccountId("ACC");
        transaction.setTitle("Aluguel");
        transaction.setValue(BigDecimal.TEN);
        transaction.setStatus(TransactionStatus.PENDING);
        return transaction;
    }

    private UpdateTransactionRequestDTO request(UUID categoryId, boolean income) {
        return new UpdateTransactionRequestDTO(BigDecimal.TEN, "Aluguel", null, categoryId, income, null, null, false);
    }

    private Category category(boolean income, String title) {
        Category category = new Category();
        category.setId(UUID.randomUUID());
        category.setIncome(income);
        category.setTitle(title);
        return category;
    }
}
