package com.edu.silva.payments.gateway;

import com.edu.silva.payments.exceptions.PaymentExceptions;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stripe.StripeClient;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.exception.StripeException;
import com.stripe.model.Account;
import com.stripe.model.AccountLink;
import com.stripe.model.Event;
import com.stripe.model.Invoice;
import com.stripe.model.InvoicePayment;
import com.stripe.model.LoginLink;
import com.stripe.model.PaymentLink;
import com.stripe.model.Refund;
import com.stripe.model.StripeCollection;
import com.stripe.model.Subscription;
import com.stripe.model.SubscriptionItem;
import com.stripe.model.checkout.Session;
import com.stripe.net.RequestOptions;
import com.stripe.net.Webhook;
import com.stripe.param.AccountCreateParams;
import com.stripe.param.AccountLinkCreateParams;
import com.stripe.param.AccountLoginLinkCreateParams;
import com.stripe.param.CustomerCreateParams;
import com.stripe.param.InvoiceListParams;
import com.stripe.param.InvoicePaymentListParams;
import com.stripe.param.PaymentLinkCreateParams;
import com.stripe.param.PaymentLinkUpdateParams;
import com.stripe.param.RefundCreateParams;
import com.stripe.param.SubscriptionUpdateParams;
import com.stripe.param.checkout.SessionCreateParams;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

@Component
public class StripePaymentGatewayImpl implements StripePaymentGateway {

    private static final int CONNECT_TIMEOUT_MS = 5_000;
    private static final int READ_TIMEOUT_MS = 15_000;
    private static final String META_USER_ID = "userId";
    private static final String META_PLAN_CODE = "planCode";
    private static final String META_CYCLE = "cycle";

    private final ObjectMapper objectMapper;
    private final StripeClient stripeClient;
    private final String webhookSecret;
    private final String connectWebhookSecret;
    private final boolean secretKeyConfigured;

    public StripePaymentGatewayImpl(
            ObjectMapper objectMapper,
            @Value("${stripe.secret-key:}") String secretKey,
            @Value("${stripe.webhook-secret:}") String webhookSecret,
            @Value("${stripe.connect-webhook-secret:}") String connectWebhookSecret,
            @Value("${stripe.api-base:}") String apiBase
    ) {
        this.objectMapper = objectMapper;
        this.webhookSecret = webhookSecret;
        this.connectWebhookSecret = connectWebhookSecret;
        this.secretKeyConfigured = secretKey != null && !secretKey.isBlank();
        if (secretKeyConfigured) {
            StripeClient.StripeClientBuilder builder = StripeClient.builder()
                    .setApiKey(secretKey)
                    .setConnectTimeout(CONNECT_TIMEOUT_MS)
                    .setReadTimeout(READ_TIMEOUT_MS)
                    .setMaxNetworkRetries(1);
            if (apiBase != null && !apiBase.isBlank()) {
                builder.setApiBase(apiBase);
            }
            this.stripeClient = builder.build();
        } else {
            this.stripeClient = null;
        }
    }

    @Override
    public CreatedPaymentLink createPaymentLink(CreatePaymentLinkCommand command) {
        StripeClient client = requireClient();

        String stripeCurrency = command.currency().toLowerCase(Locale.ROOT);
        long baseCents = command.baseAmountCents() != null ? command.baseAmountCents() : command.amountCents();
        long feeCents = command.feeAmountCents() != null ? command.feeAmountCents() : 0L;

        PaymentLinkCreateParams.LineItem.PriceData.ProductData productData =
                PaymentLinkCreateParams.LineItem.PriceData.ProductData.builder()
                        .setName(command.productName())
                        .setDescription(command.productDescription())
                        .build();

        PaymentLinkCreateParams.LineItem.PriceData priceData =
                PaymentLinkCreateParams.LineItem.PriceData.builder()
                        .setCurrency(stripeCurrency)
                        .setUnitAmount(baseCents)
                        .setProductData(productData)
                        .build();

        PaymentLinkCreateParams.LineItem lineItem = PaymentLinkCreateParams.LineItem.builder()
                .setQuantity(1L)
                .setPriceData(priceData)
                .build();

        PaymentLinkCreateParams.Builder params = PaymentLinkCreateParams.builder()
                .setCurrency(stripeCurrency)
                .addLineItem(lineItem)
                .addPaymentMethodType(PaymentLinkCreateParams.PaymentMethodType.CARD)
                .addPaymentMethodType(PaymentLinkCreateParams.PaymentMethodType.PIX);

        if (feeCents > 0) {
            PaymentLinkCreateParams.LineItem.PriceData.ProductData feeProduct =
                    PaymentLinkCreateParams.LineItem.PriceData.ProductData.builder()
                            .setName("Taxa de pagamento (cartão)")
                            .setDescription("Acréscimo estimado para cobrir a taxa de cartão")
                            .build();
            PaymentLinkCreateParams.LineItem.PriceData feePrice =
                    PaymentLinkCreateParams.LineItem.PriceData.builder()
                            .setCurrency(stripeCurrency)
                            .setUnitAmount(feeCents)
                            .setProductData(feeProduct)
                            .build();
            params.addLineItem(PaymentLinkCreateParams.LineItem.builder()
                    .setQuantity(1L)
                    .setPriceData(feePrice)
                    .build());
        }

        if (command.metadataBudgetId() != null && !command.metadataBudgetId().isBlank()) {
            params.putMetadata("budgetId", command.metadataBudgetId());
        }
        if (command.metadataUserId() != null && !command.metadataUserId().isBlank()) {
            params.putMetadata("userId", command.metadataUserId());
        }

        if (command.returnUrl() != null && !command.returnUrl().isBlank()) {
            params.setAfterCompletion(PaymentLinkCreateParams.AfterCompletion.builder()
                    .setType(PaymentLinkCreateParams.AfterCompletion.Type.REDIRECT)
                    .setRedirect(PaymentLinkCreateParams.AfterCompletion.Redirect.builder()
                            .setUrl(command.returnUrl())
                            .build())
                    .build());
        }

        RequestOptions options = requestOptions(command.stripeAccountId());
        try {
            PaymentLink link = options == null
                    ? client.v1().paymentLinks().create(params.build())
                    : client.v1().paymentLinks().create(params.build(), options);
            if (link == null || link.getId() == null || link.getId().isBlank()
                    || link.getUrl() == null || link.getUrl().isBlank()) {
                throw new PaymentExceptions.PaymentGatewayException(
                        "Resposta inválida do provedor de pagamento");
            }
            return new CreatedPaymentLink(link.getId(), link.getUrl());
        } catch (StripeException e) {
            throw new PaymentExceptions.PaymentGatewayException(
                    "Falha ao criar link de pagamento no provedor");
        }
    }

    @Override
    public void deactivatePaymentLink(String stripePaymentLinkId, String stripeAccountId) {
        StripeClient client = requireClient();
        if (stripePaymentLinkId == null || stripePaymentLinkId.isBlank()) {
            return;
        }
        try {
            PaymentLinkUpdateParams params = PaymentLinkUpdateParams.builder()
                    .setActive(false)
                    .build();
            RequestOptions options = requestOptions(stripeAccountId);
            if (options == null) {
                client.v1().paymentLinks().update(stripePaymentLinkId, params);
            } else {
                client.v1().paymentLinks().update(stripePaymentLinkId, params, options);
            }
        } catch (StripeException e) {
            throw new PaymentExceptions.PaymentGatewayException(
                    "Falha ao desativar link de pagamento no provedor");
        }
    }

    @Override
    public StripeAccountState createExpressAccount(CreateExpressAccountCommand command) {
        StripeClient client = requireClient();
        AccountCreateParams.Capabilities capabilities = AccountCreateParams.Capabilities.builder()
                .setCardPayments(AccountCreateParams.Capabilities.CardPayments.builder()
                        .setRequested(true)
                        .build())
                .setPixPayments(AccountCreateParams.Capabilities.PixPayments.builder()
                        .setRequested(true)
                        .build())
                .setTransfers(AccountCreateParams.Capabilities.Transfers.builder()
                        .setRequested(true)
                        .build())
                .build();
        AccountCreateParams.Builder builder = AccountCreateParams.builder()
                .setType(AccountCreateParams.Type.EXPRESS)
                .setCountry(command.country())
                .setDefaultCurrency("brl")
                .setCapabilities(capabilities)
                .putMetadata(META_USER_ID, command.userId());
        if (command.email() != null && !command.email().isBlank()) {
            builder.setEmail(command.email());
        }
        try {
            Account account = client.v1().accounts().create(builder.build());
            return parseAccountState(account);
        } catch (StripeException e) {
            throw new PaymentExceptions.PaymentGatewayException(
                    "Falha ao criar conta de recebimento no provedor de pagamento");
        }
    }

    @Override
    public StripeAccountState retrieveAccount(String stripeAccountId) {
        StripeClient client = requireClient();
        if (stripeAccountId == null || stripeAccountId.isBlank()) {
            throw new PaymentExceptions.BadRequestException("stripeAccountId é obrigatório");
        }
        try {
            return parseAccountState(client.v1().accounts().retrieve(stripeAccountId));
        } catch (StripeException e) {
            throw new PaymentExceptions.PaymentGatewayException(
                    "Falha ao consultar conta de recebimento no provedor de pagamento");
        }
    }

    @Override
    public String createAccountOnboardingLink(String stripeAccountId, String refreshUrl, String returnUrl) {
        StripeClient client = requireClient();
        AccountLinkCreateParams params = AccountLinkCreateParams.builder()
                .setAccount(stripeAccountId)
                .setType(AccountLinkCreateParams.Type.ACCOUNT_ONBOARDING)
                .setRefreshUrl(refreshUrl)
                .setReturnUrl(returnUrl)
                .build();
        try {
            AccountLink link = client.v1().accountLinks().create(params);
            if (link == null || link.getUrl() == null || link.getUrl().isBlank()) {
                throw new PaymentExceptions.PaymentGatewayException(
                        "Resposta inválida do provedor de pagamento");
            }
            return link.getUrl();
        } catch (StripeException e) {
            throw new PaymentExceptions.PaymentGatewayException(
                    "Falha ao iniciar cadastro de recebimento no provedor de pagamento");
        }
    }

    @Override
    public String createAccountLoginLink(String stripeAccountId) {
        StripeClient client = requireClient();
        if (stripeAccountId == null || stripeAccountId.isBlank()) {
            throw new PaymentExceptions.BadRequestException("stripeAccountId é obrigatório");
        }
        try {
            LoginLink link = client.v1().accounts().loginLinks().create(
                    stripeAccountId, AccountLoginLinkCreateParams.builder().build());
            if (link == null || link.getUrl() == null || link.getUrl().isBlank()) {
                throw new PaymentExceptions.PaymentGatewayException(
                        "Resposta inválida do provedor de pagamento");
            }
            return link.getUrl();
        } catch (StripeException e) {
            throw new PaymentExceptions.PaymentGatewayException(
                    "Falha ao abrir o painel de recebimentos no provedor de pagamento");
        }
    }

    @Override
    public CreatedCustomer createCustomer(CreateCustomerCommand command) {
        StripeClient client = requireClient();
        CustomerCreateParams.Builder builder = CustomerCreateParams.builder();
        if (command.email() != null && !command.email().isBlank()) {
            builder.setEmail(command.email());
        }
        if (command.name() != null && !command.name().isBlank()) {
            builder.setName(command.name());
        }
        if (command.metadata() != null && !command.metadata().isEmpty()) {
            builder.setMetadata(command.metadata());
        }
        try {
            com.stripe.model.Customer customer = client.v1().customers().create(builder.build());
            if (customer == null || customer.getId() == null || customer.getId().isBlank()) {
                throw new PaymentExceptions.PaymentGatewayException(
                        "Resposta inválida do provedor de pagamento");
            }
            return new CreatedCustomer(customer.getId());
        } catch (StripeException e) {
            throw new PaymentExceptions.PaymentGatewayException(
                    "Falha ao criar cliente no provedor de pagamento");
        }
    }

    @Override
    public CreatedCheckoutSession createCheckoutSession(CreateCheckoutSessionCommand command) {
        StripeClient client = requireClient();
        SessionCreateParams.SubscriptionData.Builder subscriptionData =
                SessionCreateParams.SubscriptionData.builder()
                        .putAllMetadata(safeMetadata(command.metadata()));
        if (command.trialPeriodDays() != null && command.trialPeriodDays() > 0) {
            subscriptionData.setTrialPeriodDays(command.trialPeriodDays().longValue());
        }

        SessionCreateParams.Builder builder = SessionCreateParams.builder()
                .setMode(SessionCreateParams.Mode.SUBSCRIPTION)
                .setCustomer(command.stripeCustomerId())
                .setSuccessUrl(command.successUrl())
                .setCancelUrl(command.cancelUrl())
                .addLineItem(SessionCreateParams.LineItem.builder()
                        .setPrice(command.stripePriceId())
                        .setQuantity(1L)
                        .build())
                .putAllMetadata(safeMetadata(command.metadata()))
                .setSubscriptionData(subscriptionData.build());
        if (command.clientReferenceId() != null && !command.clientReferenceId().isBlank()) {
            builder.setClientReferenceId(command.clientReferenceId());
        }
        try {
            Session session = client.v1().checkout().sessions().create(builder.build());
            if (session == null || session.getId() == null || session.getId().isBlank()
                    || session.getUrl() == null || session.getUrl().isBlank()) {
                throw new PaymentExceptions.PaymentGatewayException(
                        "Resposta inválida do provedor de pagamento");
            }
            Instant expiresAt = session.getExpiresAt() == null
                    ? null
                    : Instant.ofEpochSecond(session.getExpiresAt());
            return new CreatedCheckoutSession(session.getId(), session.getUrl(), expiresAt);
        } catch (StripeException e) {
            throw new PaymentExceptions.PaymentGatewayException(
                    "Falha ao criar sessão de checkout no provedor de pagamento");
        }
    }

    @Override
    public CreatedPortalSession createPortalSession(String stripeCustomerId, String returnUrl) {
        StripeClient client = requireClient();
        com.stripe.param.billingportal.SessionCreateParams params =
                com.stripe.param.billingportal.SessionCreateParams.builder()
                        .setCustomer(stripeCustomerId)
                        .setReturnUrl(returnUrl)
                        .build();
        try {
            com.stripe.model.billingportal.Session session =
                    client.v1().billingPortal().sessions().create(params);
            if (session == null || session.getUrl() == null || session.getUrl().isBlank()) {
                throw new PaymentExceptions.PaymentGatewayException(
                        "Resposta inválida do provedor de pagamento");
            }
            return new CreatedPortalSession(session.getUrl());
        } catch (StripeException e) {
            throw new PaymentExceptions.PaymentGatewayException(
                    "Falha ao criar sessão do portal de cobrança no provedor de pagamento");
        }
    }

    @Override
    public StripeSubscriptionState retrieveSubscription(String stripeSubscriptionId) {
        StripeClient client = requireClient();
        try {
            Subscription subscription = client.v1().subscriptions().retrieve(stripeSubscriptionId);
            return parseSubscriptionState(subscription);
        } catch (StripeException e) {
            throw new PaymentExceptions.PaymentGatewayException(
                    "Falha ao consultar assinatura no provedor de pagamento");
        }
    }

    @Override
    public StripeSubscriptionState cancelSubscription(String stripeSubscriptionId) {
        StripeClient client = requireClient();
        try {
            Subscription subscription = client.v1().subscriptions().cancel(stripeSubscriptionId);
            return parseSubscriptionState(subscription);
        } catch (StripeException e) {
            throw new PaymentExceptions.PaymentGatewayException(
                    "Falha ao cancelar assinatura no provedor de pagamento");
        }
    }

    @Override
    public StripeSubscriptionState updateCancelAtPeriodEnd(
            String stripeSubscriptionId,
            boolean cancelAtPeriodEnd
    ) {
        StripeClient client = requireClient();
        try {
            SubscriptionUpdateParams params = SubscriptionUpdateParams.builder()
                    .setCancelAtPeriodEnd(cancelAtPeriodEnd)
                    .build();
            Subscription subscription = client.v1().subscriptions().update(stripeSubscriptionId, params);
            return parseSubscriptionState(subscription);
        } catch (StripeException e) {
            throw new PaymentExceptions.PaymentGatewayException(
                    "Falha ao atualizar assinatura no provedor de pagamento");
        }
    }

    @Override
    public void expireCheckoutSession(String checkoutSessionId) {
        StripeClient client = requireClient();
        if (checkoutSessionId == null || checkoutSessionId.isBlank()) {
            return;
        }
        try {
            client.v1().checkout().sessions().expire(checkoutSessionId);
        } catch (StripeException e) {
            throw new PaymentExceptions.PaymentGatewayException(
                    "Falha ao expirar sessão de checkout no provedor de pagamento");
        }
    }

    @Override
    public Optional<StripeRefund> refundLatestCharge(String stripeSubscriptionId) {
        StripeClient client = requireClient();
        try {
            InvoiceListParams invoiceParams = InvoiceListParams.builder()
                    .setSubscription(stripeSubscriptionId)
                    .setStatus(InvoiceListParams.Status.PAID)
                    .setLimit(1L)
                    .build();
            StripeCollection<Invoice> invoices = client.v1().invoices().list(invoiceParams);
            if (invoices == null || invoices.getData() == null || invoices.getData().isEmpty()) {
                return Optional.empty();
            }
            Invoice invoice = invoices.getData().get(0);
            if (invoice == null || invoice.getId() == null || invoice.getId().isBlank()) {
                return Optional.empty();
            }

            String chargeId = null;
            String paymentIntentId = null;
            InvoicePaymentListParams paymentParams = InvoicePaymentListParams.builder()
                    .setInvoice(invoice.getId())
                    .setStatus(InvoicePaymentListParams.Status.PAID)
                    .setLimit(5L)
                    .build();
            StripeCollection<InvoicePayment> payments = client.v1().invoicePayments().list(paymentParams);
            if (payments != null && payments.getData() != null) {
                for (InvoicePayment payment : payments.getData()) {
                    if (payment == null || payment.getPayment() == null) {
                        continue;
                    }
                    InvoicePayment.Payment details = payment.getPayment();
                    String candidateCharge = trimToNull(details.getCharge());
                    String candidateIntent = trimToNull(details.getPaymentIntent());
                    if (candidateCharge != null || candidateIntent != null) {
                        chargeId = candidateCharge;
                        paymentIntentId = candidateIntent;
                        break;
                    }
                }
            }
            if (chargeId == null && paymentIntentId == null) {
                return Optional.empty();
            }

            RefundCreateParams.Builder refundParams = RefundCreateParams.builder();
            if (chargeId != null) {
                refundParams.setCharge(chargeId);
            } else {
                refundParams.setPaymentIntent(paymentIntentId);
            }
            Refund refund = client.v1().refunds().create(refundParams.build());
            if (refund == null) {
                throw new PaymentExceptions.PaymentGatewayException(
                        "Resposta inválida do provedor de pagamento");
            }
            Long amount = refund.getAmount() != null ? refund.getAmount() : invoice.getAmountPaid();
            String currency = refund.getCurrency() != null ? refund.getCurrency() : invoice.getCurrency();
            return Optional.of(new StripeRefund(
                    refund.getId(),
                    chargeId,
                    paymentIntentId,
                    amount,
                    currency == null ? null : currency.toUpperCase(Locale.ROOT),
                    refund.getStatus()
            ));
        } catch (PaymentExceptions.PaymentGatewayException e) {
            throw e;
        } catch (StripeException e) {
            throw new PaymentExceptions.PaymentGatewayException(
                    "Falha ao reembolsar cobrança no provedor de pagamento");
        }
    }

    @Override
    public StripeWebhookEvent verifyAndParseWebhook(String payload, String signatureHeader) {
        return verifyAndParseWebhook(payload, signatureHeader, webhookSecret,
                "Webhook indisponível: Stripe não configurado");
    }

    @Override
    public StripeWebhookEvent verifyAndParseConnectWebhook(String payload, String signatureHeader) {
        return verifyAndParseWebhook(payload, signatureHeader, connectWebhookSecret,
                "Webhook indisponível: Stripe Connect não configurado");
    }

    private StripeWebhookEvent verifyAndParseWebhook(
            String payload,
            String signatureHeader,
            String secret,
            String notConfiguredMessage
    ) {
        if (secret == null || secret.isBlank()) {
            throw new PaymentExceptions.PaymentGatewayNotConfiguredException(notConfiguredMessage);
        }
        if (payload == null || signatureHeader == null || signatureHeader.isBlank()) {
            throw new PaymentExceptions.InvalidWebhookSignatureException(
                    "Assinatura do webhook inválida");
        }

        Event event;
        try {
            event = Webhook.constructEvent(payload, signatureHeader, secret);
        } catch (SignatureVerificationException e) {
            throw new PaymentExceptions.InvalidWebhookSignatureException(
                    "Assinatura do webhook inválida");
        } catch (RuntimeException e) {
            throw new PaymentExceptions.InvalidWebhookPayloadException(
                    "Payload do webhook inválido");
        }

        try {
            JsonNode root = objectMapper.readTree(payload);
            JsonNode dataObject = root.path("data").path("object");
            String paymentLinkId = extractPaymentLinkId(dataObject);
            Long amountTotal = longValue(dataObject.get("amount_total"));
            String paymentStatus = text(dataObject.get("payment_status"));
            String currency = text(dataObject.get("currency"));
            String checkoutStatus = text(dataObject.get("status"));

            String eventType = event.getType();
            String subscriptionId = extractSubscriptionId(dataObject, eventType);
            String customerId = extractId(dataObject.get("customer"));
            String checkoutSessionId = isCheckoutSession(eventType, dataObject)
                    ? text(dataObject.get("id"))
                    : null;
            Map<String, String> metadata = extractMetadata(dataObject);
            String metadataUserId = metadata.get(META_USER_ID);
            if (metadataUserId == null && checkoutSessionId != null) {
                metadataUserId = trimToNull(text(dataObject.get("client_reference_id")));
            }

            String connectedAccountId = trimToNull(text(root.get("account")));
            if (connectedAccountId == null) {
                connectedAccountId = trimToNull(event.getAccount());
            }
            boolean accountEvent = eventType != null && eventType.startsWith("account.");
            JsonNode requirementsNode = dataObject.path("requirements");
            List<String> requirementsDue = extractStringList(requirementsNode.get("currently_due"));
            List<String> pastDue = extractStringList(requirementsNode.get("past_due"));
            List<String> allDue = new ArrayList<>(requirementsDue);
            for (String item : pastDue) {
                if (!allDue.contains(item)) {
                    allDue.add(item);
                }
            }
            Boolean accountDeleted = accountEvent
                    ? Boolean.FALSE
                    : null;
            if ("account.application.deauthorized".equals(eventType)
                    || (dataObject.has("deleted") && dataObject.path("deleted").asBoolean(false))) {
                accountDeleted = Boolean.TRUE;
            }

            return new StripeWebhookEvent(
                    event.getId(),
                    eventType,
                    paymentLinkId,
                    paymentStatus,
                    amountTotal,
                    currency,
                    checkoutStatus,
                    subscriptionId,
                    customerId,
                    checkoutSessionId,
                    metadataUserId,
                    metadata.get(META_PLAN_CODE),
                    metadata.get(META_CYCLE),
                    connectedAccountId,
                    boolValue(dataObject.get("charges_enabled")),
                    boolValue(dataObject.get("payouts_enabled")),
                    boolValue(dataObject.get("details_submitted")),
                    accountDeleted,
                    allDue,
                    trimToNull(text(dataObject.get("disabled_reason"))),
                    trimToNull(text(dataObject.get("country"))),
                    trimToNull(text(dataObject.get("email")))
            );
        } catch (PaymentExceptions.PaymentGatewayException e) {
            throw e;
        } catch (Exception e) {
            throw new PaymentExceptions.InvalidWebhookPayloadException(
                    "Payload do webhook inválido");
        }
    }

    private StripeAccountState parseAccountState(Account account) {
        if (account == null || account.getId() == null || account.getId().isBlank()) {
            throw new PaymentExceptions.PaymentGatewayException(
                    "Resposta inválida do provedor de pagamento");
        }
        List<String> requirements = new ArrayList<>();
        String disabledReason = null;
        if (account.getRequirements() != null) {
            if (account.getRequirements().getCurrentlyDue() != null) {
                requirements.addAll(account.getRequirements().getCurrentlyDue());
            }
            if (account.getRequirements().getPastDue() != null) {
                for (String item : account.getRequirements().getPastDue()) {
                    if (!requirements.contains(item)) {
                        requirements.add(item);
                    }
                }
            }
            disabledReason = trimToNull(account.getRequirements().getDisabledReason());
        }
        return new StripeAccountState(
                account.getId(),
                Boolean.TRUE.equals(account.getChargesEnabled()),
                Boolean.TRUE.equals(account.getPayoutsEnabled()),
                Boolean.TRUE.equals(account.getDetailsSubmitted()),
                requirements,
                disabledReason,
                trimToNull(account.getCountry()),
                trimToNull(account.getEmail())
        );
    }

    private RequestOptions requestOptions(String stripeAccountId) {
        if (stripeAccountId == null || stripeAccountId.isBlank()) {
            return null;
        }
        return RequestOptions.builder().setStripeAccount(stripeAccountId).build();
    }

    private List<String> extractStringList(JsonNode node) {
        List<String> values = new ArrayList<>();
        if (node != null && node.isArray()) {
            node.forEach(item -> {
                String value = text(item);
                if (value != null) {
                    values.add(value);
                }
            });
        }
        return values;
    }

    private Boolean boolValue(JsonNode node) {
        if (node == null || node.isNull() || !node.isBoolean()) {
            return null;
        }
        return node.asBoolean();
    }

    private StripeClient requireClient() {
        if (!secretKeyConfigured || stripeClient == null) {
            throw new PaymentExceptions.PaymentGatewayNotConfiguredException(
                    "Pagamento indisponível: Stripe não configurado");
        }
        return stripeClient;
    }

    private StripeSubscriptionState parseSubscriptionState(Subscription subscription) {
        if (subscription == null || subscription.getId() == null || subscription.getId().isBlank()) {
            throw new PaymentExceptions.PaymentGatewayException(
                    "Resposta inválida do provedor de pagamento");
        }
        String priceId = null;
        Instant periodStart = null;
        Instant periodEnd = null;
        if (subscription.getItems() != null && subscription.getItems().getData() != null
                && !subscription.getItems().getData().isEmpty()) {
            SubscriptionItem item = subscription.getItems().getData().get(0);
            if (item != null) {
                if (item.getPrice() != null) {
                    priceId = item.getPrice().getId();
                }
                if (item.getCurrentPeriodStart() != null) {
                    periodStart = Instant.ofEpochSecond(item.getCurrentPeriodStart());
                }
                if (item.getCurrentPeriodEnd() != null) {
                    periodEnd = Instant.ofEpochSecond(item.getCurrentPeriodEnd());
                }
            }
        }
        Instant trialEnd = subscription.getTrialEnd() == null
                ? null
                : Instant.ofEpochSecond(subscription.getTrialEnd());
        Map<String, String> metadata = subscription.getMetadata() == null
                ? Map.of()
                : new HashMap<>(subscription.getMetadata());
        boolean canceled = "canceled".equalsIgnoreCase(subscription.getStatus());
        boolean cancelAtPeriodEnd = Boolean.TRUE.equals(subscription.getCancelAtPeriodEnd())
                || (!canceled && subscription.getCancelAt() != null);
        return new StripeSubscriptionState(
                subscription.getId(),
                subscription.getCustomer(),
                subscription.getStatus(),
                priceId,
                periodStart,
                periodEnd,
                cancelAtPeriodEnd,
                trialEnd,
                metadata
        );
    }

    private boolean isCheckoutSession(String eventType, JsonNode dataObject) {
        if (eventType != null && eventType.startsWith("checkout.session.")) {
            return true;
        }
        return "checkout.session".equals(text(dataObject.get("object")));
    }

    private String extractSubscriptionId(JsonNode dataObject, String eventType) {
        if (eventType != null && eventType.startsWith("customer.subscription.")) {
            return trimToNull(text(dataObject.get("id")));
        }
        String direct = extractId(dataObject.get("subscription"));
        if (direct != null) {
            return direct;
        }
        JsonNode parentDetails = dataObject.path("parent").path("subscription_details");
        if (parentDetails.isObject()) {
            String nested = extractId(parentDetails.get("subscription"));
            if (nested != null) {
                return nested;
            }
        }
        return null;
    }

    private Map<String, String> extractMetadata(JsonNode dataObject) {
        JsonNode node = dataObject.get("metadata");
        if (node == null || !node.isObject()) {
            JsonNode parentDetails = dataObject.path("parent").path("subscription_details");
            node = parentDetails.isObject() ? parentDetails.get("metadata") : null;
        }
        Map<String, String> metadata = new HashMap<>();
        if (node != null && node.isObject()) {
            node.fields().forEachRemaining(entry -> {
                String value = text(entry.getValue());
                if (value != null) {
                    metadata.put(entry.getKey(), value);
                }
            });
        }
        return metadata;
    }

    private String extractPaymentLinkId(JsonNode dataObject) {
        return extractId(dataObject.get("payment_link"));
    }

    private String extractId(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isTextual()) {
            return trimToNull(node.asText());
        }
        if (node.isObject()) {
            return trimToNull(text(node.get("id")));
        }
        return null;
    }

    private Map<String, String> safeMetadata(Map<String, String> metadata) {
        return metadata == null ? Map.of() : metadata;
    }

    private Long longValue(JsonNode node) {
        if (node == null || node.isNull() || !node.isNumber()) {
            return null;
        }
        return node.asLong();
    }

    private String text(JsonNode node) {
        if (node == null || node.isNull() || !node.isTextual()) {
            return null;
        }
        return node.asText();
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
