package com.edu.silva.payments.gateway;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface StripePaymentGateway {

    CreatedPaymentLink createPaymentLink(CreatePaymentLinkCommand command);

    void deactivatePaymentLink(String stripePaymentLinkId, String stripeAccountId);

    StripeWebhookEvent verifyAndParseWebhook(String payload, String signatureHeader);

    StripeWebhookEvent verifyAndParseConnectWebhook(String payload, String signatureHeader);

    StripeAccountState createExpressAccount(CreateExpressAccountCommand command);

    StripeAccountState retrieveAccount(String stripeAccountId);

    String createAccountOnboardingLink(String stripeAccountId, String refreshUrl, String returnUrl);

    String createAccountLoginLink(String stripeAccountId);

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
            Long baseAmountCents,
            Long feeAmountCents,
            String currency,
            String productName,
            String productDescription,
            String returnUrl,
            String stripeAccountId,
            String metadataBudgetId,
            String metadataUserId
    ) {
        public CreatePaymentLinkCommand(
                Long amountCents,
                String currency,
                String productName,
                String productDescription,
                String returnUrl
        ) {
            this(amountCents, amountCents, 0L, currency, productName, productDescription,
                    returnUrl, null, null, null);
        }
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
            String metadataCycle,
            String connectedAccountId,
            Boolean accountChargesEnabled,
            Boolean accountPayoutsEnabled,
            Boolean accountDetailsSubmitted,
            Boolean accountDeleted,
            List<String> accountRequirementsDue,
            String accountDisabledReason,
            String accountCountry,
            String accountEmail
    ) {
        public StripeWebhookEvent(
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
            this(eventId, eventType, stripePaymentLinkId, paymentStatus, amountTotal, currency,
                    checkoutStatus, subscriptionId, customerId, checkoutSessionId, metadataUserId,
                    metadataPlanCode, metadataCycle, null, null, null, null, null, List.of(), null,
                    null, null);
        }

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

    record CreateExpressAccountCommand(
            String userId,
            String email,
            String name,
            String country
    ) {
    }

    record StripeAccountState(
            String stripeAccountId,
            boolean chargesEnabled,
            boolean payoutsEnabled,
            boolean detailsSubmitted,
            List<String> requirementsDue,
            String disabledReason,
            String country,
            String email
    ) {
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
