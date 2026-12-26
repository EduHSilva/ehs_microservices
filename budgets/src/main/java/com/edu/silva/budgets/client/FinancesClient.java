package com.edu.silva.budgets.client;

import java.util.List;
import java.util.UUID;

public interface FinancesClient {

    List<FinanceAccountResult> listOwnedAccounts(UUID userId);

    FinanceAccountResult createPjAccount(UUID userId, String name);

    List<IncomeCategoryResult> listIncomeCategories(UUID userId);

    IncomeTransactionResult createIncome(UUID userId, CreateIncomeCommand command);
}
