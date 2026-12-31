package com.silva.edu.finances.services.impl;

import com.silva.edu.finances.domain.dtos.request.CreateFinanceAccountRequest;
import com.silva.edu.finances.domain.dtos.request.InternalExpenseTransactionRequest;
import com.silva.edu.finances.domain.dtos.request.InternalIncomeTransactionRequest;
import com.silva.edu.finances.domain.dtos.response.CategoryResponseDTO;
import com.silva.edu.finances.domain.dtos.response.FinanceAccountResponse;
import com.silva.edu.finances.domain.dtos.response.InternalFinanceAccountResponse;
import com.silva.edu.finances.domain.dtos.response.InternalDeleteTransactionResponse;
import com.silva.edu.finances.domain.dtos.response.InternalExpenseTransactionResponse;
import com.silva.edu.finances.domain.dtos.response.InternalIncomeTransactionResponse;
import com.silva.edu.finances.domain.entities.Category;
import com.silva.edu.finances.domain.entities.FinanceAccount;
import com.silva.edu.finances.domain.entities.Transaction;
import com.silva.edu.finances.domain.enums.FinancialAccountType;
import com.silva.edu.finances.domain.enums.TransactionEntryType;
import com.silva.edu.finances.domain.enums.TransactionStatus;
import com.silva.edu.finances.infra.config.UserContext;
import com.silva.edu.finances.infra.exceptions.CustomExceptions;
import com.silva.edu.finances.repositories.CategoryRepository;
import com.silva.edu.finances.repositories.FinanceAccountRepository;
import com.silva.edu.finances.repositories.TransactionRepository;
import com.silva.edu.finances.services.CategoryService;
import com.silva.edu.finances.services.FinanceAccountService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FinanceIntegrationServiceImplTest {

    @Mock
    private FinanceAccountRepository accounts;
    @Mock
    private FinanceAccountService accountService;
    @Mock
    private CategoryService categoryService;
    @Mock
    private CategoryRepository categories;
    @Mock
    private TransactionRepository transactions;

    private FinanceIntegrationServiceImpl service;
    private UUID userId;

    @BeforeEach
    void setUp() {
        service = new FinanceIntegrationServiceImpl(
                accounts, accountService, categoryService, categories, transactions);
        userId = UUID.randomUUID();
        UserContext.setUser(userId);
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    private FinanceAccount account(String id, UUID owner, FinancialAccountType type) {
        FinanceAccount account = new FinanceAccount();
        account.setId(id);
        account.setOwnerId(owner);
        account.setName("Conta " + id);
        account.setType(type);
        account.setCurrency("BRL");
        return account;
    }

    private Category category(UUID id, UUID owner, boolean income) {
        Category category = new Category();
        category.setId(id);
        category.setUserId(owner);
        category.setTitle("Categoria");
        category.setIncome(income);
        return category;
    }

    private InternalIncomeTransactionRequest incomeRequest(String accountId, UUID categoryId, String title,
                                                          String importKey, String importSource) {
        return new InternalIncomeTransactionRequest(
                accountId, categoryId, new BigDecimal("25.50"), title,
                LocalDate.of(2026, 1, 9), importKey, importSource);
    }

    private InternalExpenseTransactionRequest expenseRequest(String accountId, UUID categoryId, String title,
                                                             String importKey, String importSource) {
        return new InternalExpenseTransactionRequest(
                accountId, categoryId, new BigDecimal("123.45"), title,
                LocalDate.of(2026, 2, 10), importKey, importSource);
    }

    @Test
    void shouldListOwnedAccountsMapped() {
        when(accounts.findAllByOwnerId(userId)).thenReturn(List.of(
                account("acc-1", userId, FinancialAccountType.PJ)));

        List<InternalFinanceAccountResponse> result = service.listOwnedAccounts();

        assertThat(result).containsExactly(new InternalFinanceAccountResponse(
                "acc-1", "Conta acc-1", FinancialAccountType.PJ, "BRL"));
    }

    @Test
    void shouldCreatePjAccountThroughAccountService() {
        when(accountService.create(any())).thenReturn(new FinanceAccountResponse(
                "acc-new", "Minha PJ", FinancialAccountType.PJ, BigDecimal.ZERO, BigDecimal.ZERO, "BRL", "OWNER"));

        InternalFinanceAccountResponse created = service.createPjAccount("  Minha PJ  ");

        ArgumentCaptor<CreateFinanceAccountRequest> captor =
                ArgumentCaptor.forClass(CreateFinanceAccountRequest.class);
        verify(accountService).create(captor.capture());
        assertThat(captor.getValue()).isEqualTo(new CreateFinanceAccountRequest(
                "Minha PJ", FinancialAccountType.PJ, BigDecimal.ZERO));
        assertThat(created.id()).isEqualTo("acc-new");
        assertThat(created.type()).isEqualTo(FinancialAccountType.PJ);
    }

    @Test
    void shouldDelegateIncomeCategories() {
        List<CategoryResponseDTO> categoriesList = List.of(new CategoryResponseDTO());
        when(categoryService.listIncomeCategories()).thenReturn(categoriesList);

        assertThat(service.listIncomeCategories()).isSameAs(categoriesList);
        verify(categoryService).listIncomeCategories();
    }

    @Test
    void shouldRejectIncomeIntoSomeoneElsesAccount() {
        when(accountService.requireAccount("acc-other")).thenReturn(
                account("acc-other", UUID.randomUUID(), FinancialAccountType.PJ));

        assertThatThrownBy(() -> service.createIncome(
                incomeRequest("acc-other", UUID.randomUUID(), "T", "key", null)))
                .isInstanceOf(CustomExceptions.BadRequestException.class)
                .hasMessage("A conta de destino deve ser uma conta PJ própria");
        verify(transactions, never()).save(any());
    }

    @Test
    void shouldRejectIncomeIntoOwnPfAccount() {
        when(accountService.requireAccount("acc-pf")).thenReturn(
                account("acc-pf", userId, FinancialAccountType.PF));

        assertThatThrownBy(() -> service.createIncome(
                incomeRequest("acc-pf", UUID.randomUUID(), "T", "key", null)))
                .isInstanceOf(CustomExceptions.BadRequestException.class)
                .hasMessage("A conta de destino deve ser uma conta PJ própria");
        verify(transactions, never()).save(any());
    }

    @Test
    void shouldReturnExistingTransactionIdempotently() {
        Transaction existing = new Transaction();
        existing.setId(UUID.randomUUID());
        when(accountService.requireAccount("acc-pj")).thenReturn(
                account("acc-pj", userId, FinancialAccountType.PJ));
        when(transactions.findByImportKeyIncludingDeleted(userId, "acc-pj", "budget-1"))
                .thenReturn(Optional.of(existing));

        InternalIncomeTransactionResponse response = service.createIncome(
                incomeRequest("acc-pj", UUID.randomUUID(), "T", " budget-1 ", "BUDGETS"));

        assertThat(response.transactionId()).isEqualTo(existing.getId());
        assertThat(response.created()).isFalse();
        verify(categories, never()).findById(any());
        verify(transactions, never()).save(any());
    }

    @Test
    void shouldRejectCategoryThatDoesNotBelongToUser() {
        UUID categoryId = UUID.randomUUID();
        when(accountService.requireAccount("acc-pj")).thenReturn(
                account("acc-pj", userId, FinancialAccountType.PJ));
        when(transactions.findByImportKeyIncludingDeleted(userId, "acc-pj", "key"))
                .thenReturn(Optional.empty());
        when(categories.findById(categoryId)).thenReturn(Optional.of(
                category(categoryId, UUID.randomUUID(), true)));

        assertThatThrownBy(() -> service.createIncome(
                incomeRequest("acc-pj", categoryId, "T", "key", null)))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class);
        verify(transactions, never()).save(any());
    }

    @Test
    void shouldRejectExpenseCategory() {
        UUID categoryId = UUID.randomUUID();
        when(accountService.requireAccount("acc-pj")).thenReturn(
                account("acc-pj", userId, FinancialAccountType.PJ));
        when(transactions.findByImportKeyIncludingDeleted(userId, "acc-pj", "key"))
                .thenReturn(Optional.empty());
        when(categories.findById(categoryId)).thenReturn(Optional.of(
                category(categoryId, userId, false)));

        assertThatThrownBy(() -> service.createIncome(
                incomeRequest("acc-pj", categoryId, "T", "key", null)))
                .isInstanceOf(CustomExceptions.BadRequestException.class)
                .hasMessage("A categoria selecionada deve ser uma categoria de entrada");
        verify(transactions, never()).save(any());
    }

    @Test
    void shouldCreateIncomeTransactionWithUtcNoonDateAndDefaultSource() {
        UUID categoryId = UUID.randomUUID();
        Category category = category(categoryId, userId, true);
        Transaction saved = new Transaction();
        saved.setId(UUID.randomUUID());
        when(accountService.requireAccount("acc-pj")).thenReturn(
                account("acc-pj", userId, FinancialAccountType.PJ));
        when(transactions.findByImportKeyIncludingDeleted(userId, "acc-pj", "budget-1"))
                .thenReturn(Optional.empty());
        when(categories.findById(categoryId)).thenReturn(Optional.of(category));
        when(transactions.save(any(Transaction.class))).thenReturn(saved);

        InternalIncomeTransactionResponse response = service.createIncome(
                incomeRequest(" acc-pj ", categoryId, "  Orçamento Proposta  ", " budget-1 ", "  "));

        ArgumentCaptor<Transaction> captor = ArgumentCaptor.forClass(Transaction.class);
        verify(transactions).save(captor.capture());
        Transaction created = captor.getValue();
        assertThat(created.getUserId()).isEqualTo(userId);
        assertThat(created.getAccountId()).isEqualTo("acc-pj");
        assertThat(created.getImportKey()).isEqualTo("budget-1");
        assertThat(created.getImportSource()).isEqualTo("BUDGETS");
        assertThat(created.getTitle()).isEqualTo("Orçamento Proposta");
        assertThat(created.getValue()).isEqualByComparingTo("25.50");
        assertThat(created.isIncome()).isTrue();
        assertThat(created.getExecutionDate()).isEqualTo(
                Date.from(LocalDate.of(2026, 1, 9).atTime(12, 0).toInstant(ZoneOffset.UTC)));
        assertThat(created.getStatus()).isEqualTo(TransactionStatus.OK);
        assertThat(created.getEntryType()).isEqualTo(TransactionEntryType.NORMAL);
        assertThat(created.getCategory()).isSameAs(category);
        assertThat(response.transactionId()).isEqualTo(saved.getId());
        assertThat(response.created()).isTrue();
    }

    @Test
    void shouldUseProvidedImportSourceTrimmed() {
        UUID categoryId = UUID.randomUUID();
        Transaction saved = new Transaction();
        saved.setId(UUID.randomUUID());
        when(accountService.requireAccount("acc-pj")).thenReturn(
                account("acc-pj", userId, FinancialAccountType.PJ));
        when(transactions.findByImportKeyIncludingDeleted(userId, "acc-pj", "key"))
                .thenReturn(Optional.empty());
        when(categories.findById(categoryId)).thenReturn(Optional.of(category(categoryId, userId, true)));
        when(transactions.save(any(Transaction.class))).thenReturn(saved);

        service.createIncome(incomeRequest("acc-pj", categoryId, "T", "key", " CUSTOM "));

        ArgumentCaptor<Transaction> captor = ArgumentCaptor.forClass(Transaction.class);
        verify(transactions).save(captor.capture());
        assertThat(captor.getValue().getImportSource()).isEqualTo("CUSTOM");
    }

    @Test
    void shouldEnsureDefaultPersonalAccountWhenListingOwnedAccounts() {
        when(accounts.findAllByOwnerId(userId)).thenReturn(List.of(
                account("PF-" + userId, userId, FinancialAccountType.PF)));

        List<InternalFinanceAccountResponse> result = service.listOwnedAccounts();

        verify(accountService).getOrCreatePersonalDefault();
        assertThat(result).extracting(InternalFinanceAccountResponse::id)
                .containsExactly("PF-" + userId);
    }

    @Test
    void shouldDelegateExpenseCategories() {
        List<CategoryResponseDTO> categoriesList = List.of(new CategoryResponseDTO());
        when(categoryService.listExpenseCategories()).thenReturn(categoriesList);

        assertThat(service.listExpenseCategories()).isSameAs(categoriesList);
        verify(categoryService).listExpenseCategories();
    }

    @Test
    void shouldCreateExpenseIntoOwnPfAccount() {
        UUID categoryId = UUID.randomUUID();
        Category category = category(categoryId, userId, false);
        Transaction saved = new Transaction();
        saved.setId(UUID.randomUUID());
        when(accountService.requireAccount("acc-pf")).thenReturn(
                account("acc-pf", userId, FinancialAccountType.PF));
        when(transactions.findByImportKeyIncludingDeleted(userId, "acc-pf", "shops-list-1"))
                .thenReturn(Optional.empty());
        when(categories.findById(categoryId)).thenReturn(Optional.of(category));
        when(transactions.save(any(Transaction.class))).thenReturn(saved);

        InternalExpenseTransactionResponse response = service.createExpense(
                expenseRequest(" acc-pf ", categoryId, "  Compra mercado  ", " shops-list-1 ", "  "));

        ArgumentCaptor<Transaction> captor = ArgumentCaptor.forClass(Transaction.class);
        verify(transactions).save(captor.capture());
        Transaction created = captor.getValue();
        assertThat(created.getUserId()).isEqualTo(userId);
        assertThat(created.getAccountId()).isEqualTo("acc-pf");
        assertThat(created.getImportKey()).isEqualTo("shops-list-1");
        assertThat(created.getImportSource()).isEqualTo("SHOPS");
        assertThat(created.getTitle()).isEqualTo("Compra mercado");
        assertThat(created.getValue()).isEqualByComparingTo("123.45");
        assertThat(created.isIncome()).isFalse();
        assertThat(created.getExecutionDate()).isEqualTo(
                Date.from(LocalDate.of(2026, 2, 10).atTime(12, 0).toInstant(ZoneOffset.UTC)));
        assertThat(created.getStatus()).isEqualTo(TransactionStatus.OK);
        assertThat(created.getEntryType()).isEqualTo(TransactionEntryType.NORMAL);
        assertThat(created.getCategory()).isSameAs(category);
        assertThat(response.transactionId()).isEqualTo(saved.getId());
        assertThat(response.created()).isTrue();
    }

    @Test
    void shouldRejectExpenseIntoSomeoneElsesAccount() {
        when(accountService.requireAccount("acc-other")).thenReturn(
                account("acc-other", UUID.randomUUID(), FinancialAccountType.PJ));

        assertThatThrownBy(() -> service.createExpense(
                expenseRequest("acc-other", UUID.randomUUID(), "T", "key", null)))
                .isInstanceOf(CustomExceptions.BadRequestException.class)
                .hasMessage("A conta de destino deve ser uma conta própria");
        verify(transactions, never()).save(any());
    }

    @Test
    void shouldRejectIncomeCategoryForExpense() {
        UUID categoryId = UUID.randomUUID();
        when(accountService.requireAccount("acc-pf")).thenReturn(
                account("acc-pf", userId, FinancialAccountType.PF));
        when(categories.findById(categoryId)).thenReturn(Optional.of(category(categoryId, userId, true)));

        assertThatThrownBy(() -> service.createExpense(
                expenseRequest("acc-pf", categoryId, "T", "key", null)))
                .isInstanceOf(CustomExceptions.BadRequestException.class)
                .hasMessage("A categoria selecionada deve ser uma categoria de saída");
        verify(transactions, never()).save(any());
    }

    @Test
    void shouldRejectExpenseCategoryThatDoesNotBelongToUser() {
        UUID categoryId = UUID.randomUUID();
        when(accountService.requireAccount("acc-pf")).thenReturn(
                account("acc-pf", userId, FinancialAccountType.PF));
        when(categories.findById(categoryId)).thenReturn(Optional.of(
                category(categoryId, UUID.randomUUID(), false)));

        assertThatThrownBy(() -> service.createExpense(
                expenseRequest("acc-pf", categoryId, "T", "key", null)))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class);
        verify(transactions, never()).save(any());
    }

    @Test
    void shouldUpdateExistingExpenseOnSameImportKey() {
        UUID categoryId = UUID.randomUUID();
        UUID existingId = UUID.randomUUID();
        Category newCategory = category(categoryId, userId, false);
        Transaction existing = new Transaction();
        existing.setId(existingId);
        existing.setUserId(userId);
        existing.setAccountId("acc-pf");
        existing.setImportKey("shops-list-1");
        existing.setIncome(false);
        existing.setStatus(TransactionStatus.DELETED);
        when(accountService.requireAccount("acc-pf")).thenReturn(
                account("acc-pf", userId, FinancialAccountType.PF));
        when(transactions.findByImportKeyIncludingDeleted(userId, "acc-pf", "shops-list-1"))
                .thenReturn(Optional.of(existing));
        when(categories.findById(categoryId)).thenReturn(Optional.of(newCategory));
        when(transactions.save(existing)).thenReturn(existing);

        InternalExpenseTransactionResponse response = service.createExpense(
                expenseRequest("acc-pf", categoryId, "Lista editada", "shops-list-1", " CUSTOM "));

        verify(transactions).save(existing);
        assertThat(existing.getId()).isEqualTo(existingId);
        assertThat(existing.getTitle()).isEqualTo("Lista editada");
        assertThat(existing.getValue()).isEqualByComparingTo("123.45");
        assertThat(existing.getImportSource()).isEqualTo("CUSTOM");
        assertThat(existing.getStatus()).isEqualTo(TransactionStatus.OK);
        assertThat(existing.isIncome()).isFalse();
        assertThat(existing.getCategory()).isSameAs(newCategory);
        assertThat(response.transactionId()).isEqualTo(existingId);
        assertThat(response.created()).isFalse();
    }

    @Test
    void shouldDeleteExpenseIdempotently() {
        Transaction existing = new Transaction();
        existing.setId(UUID.randomUUID());
        existing.setStatus(TransactionStatus.OK);
        when(transactions.findByImportKeyIncludingDeleted(userId, "acc-pf", "shops-list-1"))
                .thenReturn(Optional.of(existing));
        when(transactions.save(existing)).thenReturn(existing);

        InternalDeleteTransactionResponse first = service.deleteExpense(" acc-pf ", " shops-list-1 ");

        assertThat(first.deleted()).isTrue();
        assertThat(existing.getStatus()).isEqualTo(TransactionStatus.DELETED);
        verify(transactions).save(existing);
    }

    @Test
    void shouldReportNotDeletedWhenExpenseMissingOrAlreadyDeleted() {
        Transaction deleted = new Transaction();
        deleted.setId(UUID.randomUUID());
        deleted.setStatus(TransactionStatus.DELETED);
        when(transactions.findByImportKeyIncludingDeleted(userId, "acc-pf", "missing"))
                .thenReturn(Optional.empty());
        when(transactions.findByImportKeyIncludingDeleted(userId, "acc-pf", "already"))
                .thenReturn(Optional.of(deleted));

        assertThat(service.deleteExpense("acc-pf", "missing").deleted()).isFalse();
        assertThat(service.deleteExpense("acc-pf", "already").deleted()).isFalse();
        verify(transactions, never()).save(any());
    }

    @Test
    void shouldRejectBlankDeleteExpenseParameters() {
        assertThatThrownBy(() -> service.deleteExpense(" ", "key"))
                .isInstanceOf(CustomExceptions.BadRequestException.class);
        assertThatThrownBy(() -> service.deleteExpense("acc-pf", " "))
                .isInstanceOf(CustomExceptions.BadRequestException.class);
    }
}
