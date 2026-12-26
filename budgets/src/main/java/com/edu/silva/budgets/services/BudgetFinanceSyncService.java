package com.edu.silva.budgets.services;

import com.edu.silva.budgets.domain.dtos.responses.BudgetResponseDTO;
import com.edu.silva.budgets.domain.entities.Budget;

import java.util.UUID;

public interface BudgetFinanceSyncService {

    /** Sincroniza de forma idempotente um orçamento pago com o Finanças, se elegível. */
    void syncIfEligible(Budget budget);

    /** Nova tentativa manual pelo dono do orçamento pago. */
    BudgetResponseDTO retrySync(UUID budgetId);
}
