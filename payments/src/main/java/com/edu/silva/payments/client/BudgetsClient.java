package com.edu.silva.payments.client;

import com.edu.silva.payments.domain.dtos.BudgetPaymentCallbackRequest;

public interface BudgetsClient {

    void notifyPaymentStatus(BudgetPaymentCallbackRequest request);
}
