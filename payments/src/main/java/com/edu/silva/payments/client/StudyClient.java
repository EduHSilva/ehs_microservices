package com.edu.silva.payments.client;

import com.edu.silva.payments.domain.dtos.StudyCreditConfirmRequest;

public interface StudyClient {
    void confirmCreditPurchase(StudyCreditConfirmRequest request);
}
