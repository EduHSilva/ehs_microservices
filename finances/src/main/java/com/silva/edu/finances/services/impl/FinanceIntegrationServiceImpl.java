package com.silva.edu.finances.services.impl;

import com.silva.edu.finances.domain.dtos.request.CreateFinanceAccountRequest;
import com.silva.edu.finances.domain.dtos.request.InternalExpenseTransactionRequest;
import com.silva.edu.finances.domain.dtos.request.InternalIncomeTransactionRequest;
import com.silva.edu.finances.domain.dtos.response.CategoryResponseDTO;
import com.silva.edu.finances.domain.dtos.response.FinanceAccountResponse;
import com.silva.edu.finances.domain.dtos.response.InternalDeleteTransactionResponse;
import com.silva.edu.finances.domain.dtos.response.InternalExpenseTransactionResponse;
import com.silva.edu.finances.domain.dtos.response.InternalFinanceAccountResponse;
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
import com.silva.edu.finances.services.FinanceIntegrationService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@Transactional
public class FinanceIntegrationServiceImpl implements FinanceIntegrationService {

    private static final String DEFAULT_IMPORT_SOURCE = "BUDGETS";
    private static final String DEFAULT_EXPENSE_IMPORT_SOURCE = "SHOPS";

    private final FinanceAccountRepository accounts;
    private final FinanceAccountService accountService;
    private final CategoryService categoryService;
    private final CategoryRepository categories;
    private final TransactionRepository transactions;

    public FinanceIntegrationServiceImpl(FinanceAccountRepository accounts, FinanceAccountService accountService,
                                         CategoryService categoryService, CategoryRepository categories,
                                         TransactionRepository transactions) {
        this.accounts = accounts;
        this.accountService = accountService;
        this.categoryService = categoryService;
        this.categories = categories;
        this.transactions = transactions;
    }

    @Override
    public List<InternalFinanceAccountResponse> listOwnedAccounts() {
        UUID user = UserContext.getUser();
        accountService.getOrCreatePersonalDefault();
        return accounts.findAllByOwnerId(user).stream().map(this::toResponse).toList();
    }

    @Override
    public InternalFinanceAccountResponse createPjAccount(String name) {
        FinanceAccountResponse created = accountService.create(new CreateFinanceAccountRequest(
                name.trim(), FinancialAccountType.PJ, BigDecimal.ZERO));
        return new InternalFinanceAccountResponse(created.id(), created.name(), created.type(), created.currency());
    }

    @Override
    public List<CategoryResponseDTO> listIncomeCategories() {
        return categoryService.listIncomeCategories();
    }

    @Override
    public List<CategoryResponseDTO> listExpenseCategories() {
        return categoryService.listExpenseCategories();
    }

    @Override
    public InternalIncomeTransactionResponse createIncome(InternalIncomeTransactionRequest request) {
        UUID user = UserContext.getUser();
        String accountId = request.accountId().trim();
        FinanceAccount account = accountService.requireAccount(accountId);
        if (!account.getOwnerId().equals(user) || account.getType() != FinancialAccountType.PJ) {
            throw new CustomExceptions.BadRequestException(
                    "A conta de destino deve ser uma conta PJ própria");
        }

        String importKey = request.importKey().trim();
        Optional<Transaction> existing = transactions.findByImportKeyIncludingDeleted(user, accountId, importKey);
        if (existing.isPresent()) {
            return new InternalIncomeTransactionResponse(existing.get().getId(), false);
        }

        Category category = categories.findById(request.categoryId())
                .filter(found -> found.getStatus() != com.silva.edu.finances.domain.enums.CategoryStatus.DELETED)
                .filter(found -> user.equals(found.getUserId()))
                .orElseThrow(() -> new CustomExceptions.EntityNotFoundException(
                        Category.class.getSimpleName(), request.categoryId()));
        if (!category.isIncome()) {
            throw new CustomExceptions.BadRequestException(
                    "A categoria selecionada deve ser uma categoria de entrada");
        }

        Transaction transaction = new Transaction();
        transaction.setUserId(user);
        transaction.setAccountId(accountId);
        transaction.setImportKey(importKey);
        transaction.setImportSource(hasText(request.importSource())
                ? request.importSource().trim() : DEFAULT_IMPORT_SOURCE);
        transaction.setTitle(request.title().trim());
        transaction.setValue(request.value());
        transaction.setIncome(true);
        transaction.setExecutionDate(Date.from(request.executionDate().atTime(12, 0).toInstant(ZoneOffset.UTC)));
        transaction.setStatus(TransactionStatus.OK);
        transaction.setEntryType(TransactionEntryType.NORMAL);
        transaction.setCategory(category);
        Transaction saved = transactions.save(transaction);

        return new InternalIncomeTransactionResponse(saved.getId(), true);
    }

    @Override
    public InternalExpenseTransactionResponse createExpense(InternalExpenseTransactionRequest request) {
        UUID user = UserContext.getUser();
        String accountId = request.accountId().trim();
        FinanceAccount account = accountService.requireAccount(accountId);
        if (!account.getOwnerId().equals(user)) {
            throw new CustomExceptions.BadRequestException(
                    "A conta de destino deve ser uma conta própria");
        }

        String importKey = request.importKey().trim();
        Category category = categories.findById(request.categoryId())
                .filter(found -> found.getStatus() != com.silva.edu.finances.domain.enums.CategoryStatus.DELETED)
                .filter(found -> user.equals(found.getUserId()))
                .orElseThrow(() -> new CustomExceptions.EntityNotFoundException(
                        Category.class.getSimpleName(), request.categoryId()));
        if (category.isIncome()) {
            throw new CustomExceptions.BadRequestException(
                    "A categoria selecionada deve ser uma categoria de saída");
        }

        Optional<Transaction> existing = transactions.findByImportKeyIncludingDeleted(user, accountId, importKey);
        Transaction transaction;
        boolean created;
        if (existing.isPresent()) {
            transaction = existing.get();
            created = false;
        } else {
            transaction = new Transaction();
            transaction.setUserId(user);
            transaction.setAccountId(accountId);
            transaction.setImportKey(importKey);
            created = true;
        }
        transaction.setImportSource(hasText(request.importSource())
                ? request.importSource().trim() : DEFAULT_EXPENSE_IMPORT_SOURCE);
        transaction.setTitle(request.title().trim());
        transaction.setValue(request.value());
        transaction.setIncome(false);
        transaction.setExecutionDate(Date.from(request.executionDate().atTime(12, 0).toInstant(ZoneOffset.UTC)));
        transaction.setStatus(TransactionStatus.OK);
        transaction.setEntryType(TransactionEntryType.NORMAL);
        transaction.setCategory(category);
        Transaction saved = transactions.save(transaction);

        return new InternalExpenseTransactionResponse(saved.getId(), created);
    }

    @Override
    public InternalDeleteTransactionResponse deleteExpense(String accountId, String importKey) {
        String normalizedAccount = trimToNull(accountId);
        String normalizedKey = trimToNull(importKey);
        if (normalizedAccount == null || normalizedKey == null) {
            throw new CustomExceptions.BadRequestException(
                    "Informe a conta e a chave de importação da despesa");
        }
        UUID user = UserContext.getUser();
        Optional<Transaction> existing =
                transactions.findByImportKeyIncludingDeleted(user, normalizedAccount, normalizedKey);
        if (existing.isEmpty()
                || existing.get().getStatus() == TransactionStatus.DELETED) {
            return new InternalDeleteTransactionResponse(false);
        }
        Transaction transaction = existing.get();
        transaction.setStatus(TransactionStatus.DELETED);
        transactions.save(transaction);
        return new InternalDeleteTransactionResponse(true);
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private InternalFinanceAccountResponse toResponse(FinanceAccount account) {
        return new InternalFinanceAccountResponse(
                account.getId(), account.getName(), account.getType(), account.getCurrency());
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
