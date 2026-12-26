package com.silva.edu.finances.domain.dtos.response;

import com.silva.edu.finances.domain.enums.FinancialAccountType;

public record InternalFinanceAccountResponse(
        String id,
        String name,
        FinancialAccountType type,
        String currency
) {
}
