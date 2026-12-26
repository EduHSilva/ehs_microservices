package com.silva.edu.finances.services.impl;

import com.silva.edu.finances.domain.dtos.request.ReviewImportedTransactionRequest;
import com.silva.edu.finances.domain.dtos.request.StatementImportLineRequest;
import com.silva.edu.finances.domain.dtos.request.StatementImportRequest;
import com.silva.edu.finances.domain.dtos.response.StatementImportPreviewResponse;
import com.silva.edu.finances.domain.dtos.response.StatementImportResultResponse;
import com.silva.edu.finances.domain.dtos.response.TransactionImportAuditResponse;
import com.silva.edu.finances.domain.dtos.response.TransactionResponseDTO;
import com.silva.edu.finances.domain.entities.Category;
import com.silva.edu.finances.domain.entities.Transaction;
import com.silva.edu.finances.domain.entities.TransactionImportAudit;
import com.silva.edu.finances.domain.enums.TransactionEntryType;
import com.silva.edu.finances.domain.enums.TransactionStatus;
import com.silva.edu.finances.infra.exceptions.CustomExceptions;
import com.silva.edu.finances.infra.plan.FinancesPlanGate;
import com.silva.edu.finances.repositories.TransactionImportAuditRepository;
import com.silva.edu.finances.repositories.TransactionRepository;
import com.silva.edu.finances.services.CategoryService;
import com.silva.edu.finances.services.FinanceAccountService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Date;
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
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StatementImportServiceImplTest {

    @Mock private TransactionRepository transactions;
    @Mock private CategoryService categories;
    @Mock private FinanceAccountService accountService;
    @Mock private TransactionImportAuditRepository auditRepository;
    @Mock private FinancesPlanGate planGate;
    @InjectMocks private StatementImportServiceImpl service;

    @Test
    void previewChecksAccountOwnerPlanAndBlocksWithoutReadingTransactions() {
        String accountId = "ACC-1";
        UUID owner = UUID.randomUUID();
        when(accountService.ownerOf(accountId)).thenReturn(owner);
        doThrow(new CustomExceptions.PlanLimitExceededException(
                FinancesPlanGate.FEATURE_STATEMENT_IMPORT, 0, null, "blocked"))
                .when(planGate).requireStatementImport(owner);
        StatementImportRequest request = new StatementImportRequest(accountId, "bank",
                List.of(new StatementImportLineRequest("Padaria", BigDecimal.TEN, false,
                        LocalDate.of(2026, 11, 1), null, null)));

        assertThatThrownBy(() -> service.preview(request))
                .isInstanceOf(CustomExceptions.PlanLimitExceededException.class)
                .hasMessage("blocked");

        verify(planGate).requireStatementImport(owner);
        verifyNoInteractions(transactions, auditRepository);
    }

    @Test
    void confirmChecksAccountOwnerPlanAndBlocksWithoutSavingOrAuditing() {
        String accountId = "ACC-1";
        UUID owner = UUID.randomUUID();
        when(accountService.ownerOf(accountId)).thenReturn(owner);
        doThrow(new CustomExceptions.PlanLimitExceededException(
                FinancesPlanGate.FEATURE_STATEMENT_IMPORT, 0, null, "blocked"))
                .when(planGate).requireStatementImport(owner);
        StatementImportRequest request = new StatementImportRequest(accountId, "bank",
                List.of(new StatementImportLineRequest("Padaria", BigDecimal.TEN, false,
                        LocalDate.of(2026, 11, 1), null, null)));

        assertThatThrownBy(() -> service.confirm(request))
                .isInstanceOf(CustomExceptions.PlanLimitExceededException.class)
                .hasMessage("blocked");

        verify(planGate).requireStatementImport(owner);
        verifyNoInteractions(transactions, auditRepository);
    }

    @Test
    void shouldRejectCategoryWithDirectionDifferentFromImportLine() {
        String accountId = "ACC-1";
        UUID owner = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        when(accountService.ownerOf(accountId)).thenReturn(owner);
        when(transactions.importKeyExists(any(), any(), any())).thenReturn(false);
        when(transactions.findDeletedByImportKey(any(), any(), any())).thenReturn(Optional.empty());
        Category expenseCategory = new Category();
        expenseCategory.setId(categoryId);
        expenseCategory.setIncome(false);
        when(categories.requireAccessible(categoryId)).thenReturn(expenseCategory);

        StatementImportRequest request = new StatementImportRequest(accountId, "bank",
                List.of(new StatementImportLineRequest("Salary", BigDecimal.TEN, true,
                        LocalDate.of(2026, 11, 10), categoryId, null)));

        assertThatThrownBy(() -> service.confirm(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Category direction does not match transaction");
        verify(transactions, never()).save(any());
    }

    @Test
    void previewMarksInBatchAndExistingDuplicatesAndTrimsDescriptions() {
        String accountId = "ACC-1";
        UUID owner = UUID.randomUUID();
        when(accountService.ownerOf(accountId)).thenReturn(owner);
        when(transactions.importKeyExists(eq(owner), eq(accountId), anyString()))
                .thenReturn(false, true, false);
        List<StatementImportLineRequest> lines = List.of(
                new StatementImportLineRequest("  Padaria  ", new BigDecimal("10.00"), false,
                        LocalDate.of(2026, 11, 1), null, null),
                new StatementImportLineRequest("Padaria", new BigDecimal("10"), false,
                        LocalDate.of(2026, 11, 1), null, null),
                new StatementImportLineRequest("Mercado", new BigDecimal("20"), false,
                        LocalDate.of(2026, 11, 1), null, " ref-1 "),
                new StatementImportLineRequest("Café", new BigDecimal("5"), true,
                        LocalDate.of(2026, 11, 2), null, "REF-2"));

        StatementImportPreviewResponse response = service.preview(
                new StatementImportRequest(accountId, "bank", lines));

        assertThat(response.lines()).hasSize(4);
        assertThat(response.importable()).isEqualTo(2);
        assertThat(response.duplicates()).isEqualTo(2);
        assertThat(response.lines().get(0).row()).isEqualTo(1);
        assertThat(response.lines().get(0).description()).isEqualTo("Padaria");
        assertThat(response.lines().get(0).duplicate()).isFalse();
        assertThat(response.lines().get(0).key()).hasSize(64);
        assertThat(response.lines().get(1).row()).isEqualTo(2);
        assertThat(response.lines().get(1).description()).isEqualTo("Padaria");
        assertThat(response.lines().get(1).duplicate()).isTrue();
        assertThat(response.lines().get(1).key()).isEqualTo(response.lines().get(0).key());
        assertThat(response.lines().get(2).row()).isEqualTo(3);
        assertThat(response.lines().get(2).description()).isEqualTo("Mercado");
        assertThat(response.lines().get(2).duplicate()).isTrue();
        assertThat(response.lines().get(2).key()).hasSize(64);
        assertThat(response.lines().get(3).row()).isEqualTo(4);
        assertThat(response.lines().get(3).description()).isEqualTo("Café");
        assertThat(response.lines().get(3).duplicate()).isFalse();
        assertThat(response.lines().get(3).key()).hasSize(64)
                .isNotEqualTo(response.lines().get(0).key());
        verifyNoInteractions(auditRepository);
        verify(transactions, never()).save(any());
    }

    @Test
    void confirmSkipsDuplicatesAndImportsNewLines() {
        String accountId = "ACC-1";
        UUID owner = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        Category expenseCategory = new Category();
        expenseCategory.setId(categoryId);
        expenseCategory.setIncome(false);
        expenseCategory.setTitle("Mercado");
        when(accountService.ownerOf(accountId)).thenReturn(owner);
        when(transactions.importKeyExists(eq(owner), eq(accountId), anyString()))
                .thenReturn(false, true, false);
        when(transactions.findDeletedByImportKey(eq(owner), eq(accountId), anyString()))
                .thenReturn(Optional.empty());
        when(categories.requireAccessible(categoryId)).thenReturn(expenseCategory);
        when(transactions.save(any(Transaction.class))).thenAnswer(inv -> {
            Transaction tx = inv.getArgument(0);
            if (tx.getId() == null) tx.setId(UUID.randomUUID());
            return tx;
        });
        List<StatementImportLineRequest> lines = List.of(
                new StatementImportLineRequest("  Padaria  ", new BigDecimal("10.00"), false,
                        LocalDate.of(2026, 11, 1), null, null),
                new StatementImportLineRequest("Padaria", new BigDecimal("10"), false,
                        LocalDate.of(2026, 11, 1), null, null),
                new StatementImportLineRequest("Mercado", new BigDecimal("20"), false,
                        LocalDate.of(2026, 11, 1), null, "ref-1"),
                new StatementImportLineRequest("Mercado 2", new BigDecimal("25"), false,
                        LocalDate.of(2026, 11, 2), categoryId, null));

        StatementImportResultResponse response = service.confirm(
                new StatementImportRequest(accountId, "bank", lines));

        assertThat(response.imported()).isEqualTo(2);
        assertThat(response.duplicates()).isEqualTo(2);

        ArgumentCaptor<Transaction> txCaptor = ArgumentCaptor.forClass(Transaction.class);
        verify(transactions, times(2)).save(txCaptor.capture());
        Transaction first = txCaptor.getAllValues().get(0);
        assertThat(first.getUserId()).isEqualTo(owner);
        assertThat(first.getAccountId()).isEqualTo(accountId);
        assertThat(first.getImportKey()).hasSize(64);
        assertThat(first.getImportSource()).isEqualTo("bank");
        assertThat(first.getTitle()).isEqualTo("Padaria");
        assertThat(first.getValue()).isEqualByComparingTo(new BigDecimal("10.00"));
        assertThat(first.isIncome()).isFalse();
        assertThat(first.getExecutionDate()).isEqualTo(
                Date.from(LocalDate.of(2026, 11, 1).atTime(12, 0).toInstant(ZoneOffset.UTC)));
        assertThat(first.getStatus()).isEqualTo(TransactionStatus.REVIEW);
        assertThat(first.getEntryType()).isEqualTo(TransactionEntryType.NORMAL);
        assertThat(first.getCategory()).isNull();

        Transaction second = txCaptor.getAllValues().get(1);
        assertThat(second.getTitle()).isEqualTo("Mercado 2");
        assertThat(second.getValue()).isEqualByComparingTo(new BigDecimal("25"));
        assertThat(second.getCategory()).isSameAs(expenseCategory);
        assertThat(second.getExecutionDate()).isEqualTo(
                Date.from(LocalDate.of(2026, 11, 2).atTime(12, 0).toInstant(ZoneOffset.UTC)));
        assertThat(second.getStatus()).isEqualTo(TransactionStatus.REVIEW);

        ArgumentCaptor<TransactionImportAudit> auditCaptor = ArgumentCaptor.forClass(TransactionImportAudit.class);
        verify(auditRepository, times(2)).save(auditCaptor.capture());
        assertThat(auditCaptor.getAllValues()).allSatisfy(audit -> {
            assertThat(audit.getEvent()).isEqualTo("IMPORTED");
            assertThat(audit.getUserId()).isEqualTo(owner);
            assertThat(audit.getTransactionId()).isNotNull();
        });
        assertThat(auditCaptor.getAllValues().get(0).getTransactionId()).isEqualTo(first.getId());
        assertThat(auditCaptor.getAllValues().get(1).getTransactionId()).isEqualTo(second.getId());
    }

    @Test
    void confirmReusesDeletedTransactionAndResetsReviewFields() {
        String accountId = "ACC-1";
        UUID owner = UUID.randomUUID();
        UUID existingId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        Category expenseCategory = new Category();
        expenseCategory.setId(categoryId);
        expenseCategory.setIncome(false);
        Transaction deleted = new Transaction();
        deleted.setId(existingId);
        deleted.setUserId(owner);
        deleted.setAccountId(accountId);
        deleted.setTitle("Antiga");
        deleted.setStatus(TransactionStatus.DELETED);
        deleted.setEntryType(TransactionEntryType.CARD);
        when(accountService.ownerOf(accountId)).thenReturn(owner);
        when(transactions.importKeyExists(eq(owner), eq(accountId), anyString())).thenReturn(false);
        when(transactions.findDeletedByImportKey(eq(owner), eq(accountId), anyString()))
                .thenReturn(Optional.of(deleted));
        when(categories.requireAccessible(categoryId)).thenReturn(expenseCategory);
        when(transactions.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        StatementImportResultResponse response = service.confirm(new StatementImportRequest(accountId, "bank",
                List.of(new StatementImportLineRequest("  Nova  ", new BigDecimal("30.00"), false,
                        LocalDate.of(2026, 11, 5), categoryId, "ref-9"))));

        assertThat(response.imported()).isEqualTo(1);
        assertThat(response.duplicates()).isZero();
        assertThat(deleted.getImportSource()).isEqualTo("bank");
        assertThat(deleted.getTitle()).isEqualTo("Nova");
        assertThat(deleted.getValue()).isEqualByComparingTo(new BigDecimal("30.00"));
        assertThat(deleted.isIncome()).isFalse();
        assertThat(deleted.getExecutionDate()).isEqualTo(
                Date.from(LocalDate.of(2026, 11, 5).atTime(12, 0).toInstant(ZoneOffset.UTC)));
        assertThat(deleted.getCategory()).isSameAs(expenseCategory);
        assertThat(deleted.getEntryType()).isEqualTo(TransactionEntryType.NORMAL);
        assertThat(deleted.getStatus()).isEqualTo(TransactionStatus.REVIEW);
        verify(transactions).save(deleted);
        ArgumentCaptor<TransactionImportAudit> auditCaptor = ArgumentCaptor.forClass(TransactionImportAudit.class);
        verify(auditRepository).save(auditCaptor.capture());
        assertThat(auditCaptor.getValue().getEvent()).isEqualTo("IMPORTED");
        assertThat(auditCaptor.getValue().getTransactionId()).isEqualTo(existingId);
        assertThat(auditCaptor.getValue().getUserId()).isEqualTo(owner);
    }

    @Test
    void reviewDiscardsNotApprovedTransaction() {
        UUID id = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        Transaction transaction = importedTransaction(id, owner, "  Mercado  ");
        when(transactions.findById(id)).thenReturn(Optional.of(transaction));

        TransactionResponseDTO result = service.review(id, new ReviewImportedTransactionRequest(false, null));

        assertThat(result).isNull();
        verify(accountService).requireAccess("ACC-1");
        verifyNoInteractions(planGate);
        verify(transactions).delete(transaction);
        verify(transactions, never()).save(any(Transaction.class));
        ArgumentCaptor<TransactionImportAudit> auditCaptor = ArgumentCaptor.forClass(TransactionImportAudit.class);
        verify(auditRepository).save(auditCaptor.capture());
        assertThat(auditCaptor.getValue().getEvent()).isEqualTo("DISCARDED");
        assertThat(auditCaptor.getValue().getTransactionId()).isEqualTo(id);
        assertThat(auditCaptor.getValue().getUserId()).isEqualTo(owner);
    }

    @Test
    void reviewApprovesTransactionWithCategoryAndOkStatus() {
        UUID id = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        Transaction transaction = importedTransaction(id, owner, "Mercado");
        Category expense = new Category();
        expense.setId(categoryId);
        expense.setIncome(false);
        expense.setTitle("Mercado");
        when(transactions.findById(id)).thenReturn(Optional.of(transaction));
        when(categories.requireAccessible(categoryId)).thenReturn(expense);
        when(transactions.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        TransactionResponseDTO response = service.review(id,
                new ReviewImportedTransactionRequest(true, categoryId));

        assertThat(transaction.getStatus()).isEqualTo(TransactionStatus.OK);
        assertThat(transaction.getCategory()).isSameAs(expense);
        assertThat(response.getId()).isEqualTo(id);
        assertThat(response.getCategory()).isEqualTo("Mercado");
        assertThat(response.getCategoryID()).isEqualTo(categoryId);
        assertThat(response.getStatus()).isEqualTo(TransactionStatus.OK);
        verify(transactions).save(transaction);
        ArgumentCaptor<TransactionImportAudit> auditCaptor = ArgumentCaptor.forClass(TransactionImportAudit.class);
        verify(auditRepository).save(auditCaptor.capture());
        assertThat(auditCaptor.getValue().getEvent()).isEqualTo("APPROVED");
        assertThat(auditCaptor.getValue().getTransactionId()).isEqualTo(id);
    }

    @Test
    void reviewApprovesTransactionWithoutCategoryKeepingItNull() {
        UUID id = UUID.randomUUID();
        Transaction transaction = importedTransaction(id, UUID.randomUUID(), "Mercado");
        when(transactions.findById(id)).thenReturn(Optional.of(transaction));
        when(transactions.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        TransactionResponseDTO response = service.review(id,
                new ReviewImportedTransactionRequest(true, null));

        assertThat(transaction.getStatus()).isEqualTo(TransactionStatus.OK);
        assertThat(transaction.getCategory()).isNull();
        assertThat(response.getCategory()).isNull();
        verifyNoInteractions(categories);
        verify(auditRepository).save(any(TransactionImportAudit.class));
    }

    @Test
    void reviewRejectsTransactionNotAwaitingReview() {
        UUID id = UUID.randomUUID();
        Transaction transaction = importedTransaction(id, UUID.randomUUID(), "Mercado");
        transaction.setImportKey(null);
        when(transactions.findById(id)).thenReturn(Optional.of(transaction));

        assertThatThrownBy(() -> service.review(id, new ReviewImportedTransactionRequest(true, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Transaction is not awaiting import review");

        transaction.setImportKey("key");
        transaction.setStatus(TransactionStatus.OK);
        assertThatThrownBy(() -> service.review(id, new ReviewImportedTransactionRequest(true, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Transaction is not awaiting import review");

        verify(accountService, times(2)).requireAccess("ACC-1");
        verify(transactions, never()).save(any(Transaction.class));
        verify(transactions, never()).delete(any(Transaction.class));
        verifyNoInteractions(auditRepository);
    }

    @Test
    void reviewRejectsMissingTransaction() {
        UUID id = UUID.randomUUID();
        when(transactions.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.review(id, new ReviewImportedTransactionRequest(true, null)))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("Transaction não encontrado: " + id);

        verifyNoInteractions(accountService, auditRepository);
        verify(transactions, never()).save(any(Transaction.class));
        verify(transactions, never()).delete(any(Transaction.class));
    }

    @Test
    void auditMapsEventsAndRequiresAccess() {
        UUID id = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        Transaction transaction = importedTransaction(id, owner, "Mercado");
        TransactionImportAudit first = new TransactionImportAudit();
        first.setId(UUID.randomUUID());
        first.setTransactionId(id);
        first.setEvent("IMPORTED");
        Instant createdAt = Instant.parse("2026-11-05T12:00:00Z");
        first.setCreatedAt(createdAt);
        TransactionImportAudit second = new TransactionImportAudit();
        second.setId(UUID.randomUUID());
        second.setTransactionId(id);
        second.setEvent("APPROVED");
        when(transactions.findByIdIncludingDeleted(id)).thenReturn(Optional.of(transaction));
        when(auditRepository.findAllByTransactionIdAndUserIdOrderByCreatedAtAsc(id, owner))
                .thenReturn(List.of(first, second));

        List<TransactionImportAuditResponse> result = service.audit(id);

        verify(accountService).requireAccess("ACC-1");
        assertThat(result).hasSize(2);
        assertThat(result.get(0).id()).isEqualTo(first.getId());
        assertThat(result.get(0).transactionId()).isEqualTo(id);
        assertThat(result.get(0).event()).isEqualTo("IMPORTED");
        assertThat(result.get(0).createdAt()).isEqualTo(createdAt);
        assertThat(result.get(1).event()).isEqualTo("APPROVED");
    }

    @Test
    void auditSkipsAccessCheckForLegacyTransaction() {
        UUID id = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        Transaction transaction = importedTransaction(id, owner, "Mercado");
        transaction.setAccountId(null);
        when(transactions.findByIdIncludingDeleted(id)).thenReturn(Optional.of(transaction));
        when(auditRepository.findAllByTransactionIdAndUserIdOrderByCreatedAtAsc(id, owner))
                .thenReturn(List.of());

        List<TransactionImportAuditResponse> result = service.audit(id);

        assertThat(result).isEmpty();
        verify(accountService, never()).requireAccess(any());
    }

    @Test
    void auditRejectsMissingTransaction() {
        UUID id = UUID.randomUUID();
        when(transactions.findByIdIncludingDeleted(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.audit(id))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("Transaction não encontrado: " + id);

        verifyNoInteractions(accountService, auditRepository);
    }

    @Test
    void auditFindsDiscardedTransactionWithSoftDelete() {
        UUID id = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        Transaction transaction = importedTransaction(id, owner, "Mercado");
        transaction.setStatus(TransactionStatus.DELETED);
        TransactionImportAudit discarded = new TransactionImportAudit();
        discarded.setId(UUID.randomUUID());
        discarded.setTransactionId(id);
        discarded.setEvent("DISCARDED");
        when(transactions.findByIdIncludingDeleted(id)).thenReturn(Optional.of(transaction));
        when(auditRepository.findAllByTransactionIdAndUserIdOrderByCreatedAtAsc(id, owner))
                .thenReturn(List.of(discarded));

        List<TransactionImportAuditResponse> result = service.audit(id);

        verify(accountService).requireAccess("ACC-1");
        assertThat(result).extracting(TransactionImportAuditResponse::event).containsExactly("DISCARDED");
    }

    private Transaction importedTransaction(UUID id, UUID owner, String title) {
        Transaction transaction = new Transaction();
        transaction.setId(id);
        transaction.setUserId(owner);
        transaction.setAccountId("ACC-1");
        transaction.setImportKey("import-key");
        transaction.setTitle(title);
        transaction.setValue(BigDecimal.TEN);
        transaction.setStatus(TransactionStatus.REVIEW);
        transaction.setEntryType(TransactionEntryType.NORMAL);
        return transaction;
    }
}
