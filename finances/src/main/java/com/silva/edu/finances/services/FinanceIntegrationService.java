package com.silva.edu.finances.services;

import com.silva.edu.finances.domain.dtos.request.InternalExpenseTransactionRequest;
import com.silva.edu.finances.domain.dtos.request.InternalIncomeTransactionRequest;
import com.silva.edu.finances.domain.dtos.response.CategoryResponseDTO;
import com.silva.edu.finances.domain.dtos.response.InternalDeleteTransactionResponse;
import com.silva.edu.finances.domain.dtos.response.InternalExpenseTransactionResponse;
import com.silva.edu.finances.domain.dtos.response.InternalFinanceAccountResponse;
import com.silva.edu.finances.domain.dtos.response.InternalIncomeTransactionResponse;

import java.util.List;

public interface FinanceIntegrationService {
    List<InternalFinanceAccountResponse> listOwnedAccounts();

    InternalFinanceAccountResponse createPjAccount(String name);

    List<CategoryResponseDTO> listIncomeCategories();

    List<CategoryResponseDTO> listExpenseCategories();

    InternalIncomeTransactionResponse createIncome(InternalIncomeTransactionRequest request);

    InternalExpenseTransactionResponse createExpense(InternalExpenseTransactionRequest request);

    InternalDeleteTransactionResponse deleteExpense(String accountId, String importKey);
}
