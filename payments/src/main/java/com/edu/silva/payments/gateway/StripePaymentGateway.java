package com.edu.silva.payments.gateway;

public interface StripePaymentGateway {

    CreatedPaymentLink createPaymentLink(CreatePaymentLinkCommand command);

    void deactivatePaymentLink(String stripePaymentLinkId);

    StripeWebhookEvent verifyAndParseWebhook(String payload, String signatureHeader);

    record CreatePaymentLinkCommand(
            Long amountCents,
            String currency,
            String productName,
            String productDescription,
            String returnUrl
    ) {
    }

    record CreatedPaymentLink(String stripePaymentLinkId, String url) {
    }

    record StripeWebhookEvent(
            String eventId,
            String eventType,
            String stripePaymentLinkId,
            String paymentStatus,
            Long amountTotal,
            String currency,
            String checkoutStatus
    ) {
    }
}
