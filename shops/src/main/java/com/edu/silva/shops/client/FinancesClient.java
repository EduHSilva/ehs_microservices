package com.edu.silva.shops.client;

import java.util.List;
import java.util.UUID;

public interface FinancesClient {

    List<FinanceAccountResult> listOwnedAccounts(UUID userId);

    List<ExpenseCategoryResult> listExpenseCategories(UUID userId);

    ExpenseTransactionResult upsertExpense(UUID userId, UpsertExpenseCommand command);

    boolean deleteExpense(UUID userId, String accountId, String importKey);
}
