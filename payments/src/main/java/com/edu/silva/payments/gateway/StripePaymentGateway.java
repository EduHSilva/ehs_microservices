package com.edu.silva.payments.gateway;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;

public interface StripePaymentGateway {

    CreatedPaymentLink createPaymentLink(CreatePaymentLinkCommand command);

    void deactivatePaymentLink(String stripePaymentLinkId);

    StripeWebhookEvent verifyAndParseWebhook(String payload, String signatureHeader);

    CreatedCustomer createCustomer(CreateCustomerCommand command);

    CreatedCheckoutSession createCheckoutSession(CreateCheckoutSessionCommand command);

    CreatedPortalSession createPortalSession(String stripeCustomerId, String returnUrl);

    StripeSubscriptionState retrieveSubscription(String stripeSubscriptionId);

    StripeSubscriptionState cancelSubscription(String stripeSubscriptionId);

    StripeSubscriptionState updateCancelAtPeriodEnd(String stripeSubscriptionId, boolean cancelAtPeriodEnd);

    void expireCheckoutSession(String checkoutSessionId);

    Optional<StripeRefund> refundLatestCharge(String stripeSubscriptionId);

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
            String checkoutStatus,
            String subscriptionId,
            String customerId,
            String checkoutSessionId,
            String metadataUserId,
            String metadataPlanCode,
            String metadataCycle
    ) {
        public StripeWebhookEvent(
                String eventId,
                String eventType,
                String stripePaymentLinkId,
                String paymentStatus,
                Long amountTotal,
                String currency,
                String checkoutStatus
        ) {
            this(eventId, eventType, stripePaymentLinkId, paymentStatus, amountTotal, currency,
                    checkoutStatus, null, null, null, null, null, null);
        }
    }

    record CreateCustomerCommand(
            String userId,
            String email,
            String name,
            Map<String, String> metadata
    ) {
    }

    record CreatedCustomer(String stripeCustomerId) {
    }

    record CreateCheckoutSessionCommand(
            String stripeCustomerId,
            String stripePriceId,
            String successUrl,
            String cancelUrl,
            Integer trialPeriodDays,
            Map<String, String> metadata,
            String clientReferenceId
    ) {
    }

    record CreatedCheckoutSession(
            String sessionId,
            String url,
            Instant expiresAt
    ) {
    }

    record CreatedPortalSession(String url) {
    }

    record StripeSubscriptionState(
            String subscriptionId,
            String customerId,
            String status,
            String priceId,
            Instant currentPeriodStart,
            Instant currentPeriodEnd,
            boolean cancelAtPeriodEnd,
            Instant trialEnd,
            Map<String, String> metadata
    ) {
    }

    record StripeRefund(
            String refundId,
            String chargeId,
            String paymentIntentId,
            Long amountCents,
            String currency,
            String status
    ) {
    }
}
