package com.edu.silva.budgets.client;

public interface PaymentsClient {

    PaymentLinkResult createPaymentLink(CreatePaymentLinkCommand command);
}
