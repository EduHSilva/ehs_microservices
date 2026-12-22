package com.edu.silva.payments.gateway;

import com.edu.silva.payments.exceptions.PaymentExceptions;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stripe.StripeClient;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.exception.StripeException;
import com.stripe.model.Event;
import com.stripe.model.PaymentLink;
import com.stripe.net.Webhook;
import com.stripe.param.PaymentLinkCreateParams;
import com.stripe.param.PaymentLinkUpdateParams;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Locale;

@Component
public class StripePaymentGatewayImpl implements StripePaymentGateway {

    private static final int CONNECT_TIMEOUT_MS = 5_000;
    private static final int READ_TIMEOUT_MS = 15_000;

    private final ObjectMapper objectMapper;
    private final StripeClient stripeClient;
    private final String webhookSecret;
    private final boolean secretKeyConfigured;

    public StripePaymentGatewayImpl(
            ObjectMapper objectMapper,
            @Value("${stripe.secret-key:}") String secretKey,
            @Value("${stripe.webhook-secret:}") String webhookSecret,
            @Value("${stripe.api-base:}") String apiBase
    ) {
        this.objectMapper = objectMapper;
        this.webhookSecret = webhookSecret;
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
        if (!secretKeyConfigured || stripeClient == null) {
            throw new PaymentExceptions.PaymentGatewayNotConfiguredException(
                    "Pagamento indisponível: Stripe não configurado");
        }

        String stripeCurrency = command.currency().toLowerCase(Locale.ROOT);
        PaymentLinkCreateParams.LineItem.PriceData.ProductData productData =
                PaymentLinkCreateParams.LineItem.PriceData.ProductData.builder()
                        .setName(command.productName())
                        .setDescription(command.productDescription())
                        .build();

        PaymentLinkCreateParams.LineItem.PriceData priceData =
                PaymentLinkCreateParams.LineItem.PriceData.builder()
                        .setCurrency(stripeCurrency)
                        .setUnitAmount(command.amountCents())
                        .setProductData(productData)
                        .build();

        PaymentLinkCreateParams.LineItem lineItem = PaymentLinkCreateParams.LineItem.builder()
                .setQuantity(1L)
                .setPriceData(priceData)
                .build();

        PaymentLinkCreateParams.Builder params = PaymentLinkCreateParams.builder()
                .setCurrency(stripeCurrency)
                .addLineItem(lineItem);

        if (command.returnUrl() != null && !command.returnUrl().isBlank()) {
            params.setAfterCompletion(PaymentLinkCreateParams.AfterCompletion.builder()
                    .setType(PaymentLinkCreateParams.AfterCompletion.Type.REDIRECT)
                    .setRedirect(PaymentLinkCreateParams.AfterCompletion.Redirect.builder()
                            .setUrl(command.returnUrl())
                            .build())
                    .build());
        }

        try {
            PaymentLink link = stripeClient.v1().paymentLinks().create(params.build());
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
    public void deactivatePaymentLink(String stripePaymentLinkId) {
        if (!secretKeyConfigured || stripeClient == null) {
            throw new PaymentExceptions.PaymentGatewayNotConfiguredException(
                    "Pagamento indisponível: Stripe não configurado");
        }
        if (stripePaymentLinkId == null || stripePaymentLinkId.isBlank()) {
            return;
        }
        try {
            PaymentLinkUpdateParams params = PaymentLinkUpdateParams.builder()
                    .setActive(false)
                    .build();
            stripeClient.v1().paymentLinks().update(stripePaymentLinkId, params);
        } catch (StripeException e) {
            throw new PaymentExceptions.PaymentGatewayException(
                    "Falha ao desativar link de pagamento no provedor");
        }
    }

    @Override
    public StripeWebhookEvent verifyAndParseWebhook(String payload, String signatureHeader) {
        if (webhookSecret == null || webhookSecret.isBlank()) {
            throw new PaymentExceptions.PaymentGatewayNotConfiguredException(
                    "Webhook indisponível: Stripe não configurado");
        }
        if (payload == null || signatureHeader == null || signatureHeader.isBlank()) {
            throw new PaymentExceptions.InvalidWebhookSignatureException(
                    "Assinatura do webhook inválida");
        }

        Event event;
        try {
            event = Webhook.constructEvent(payload, signatureHeader, webhookSecret);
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

            return new StripeWebhookEvent(
                    event.getId(),
                    event.getType(),
                    paymentLinkId,
                    paymentStatus,
                    amountTotal,
                    currency,
                    checkoutStatus
            );
        } catch (Exception e) {
            throw new PaymentExceptions.InvalidWebhookPayloadException(
                    "Payload do webhook inválido");
        }
    }

    private String extractPaymentLinkId(JsonNode dataObject) {
        JsonNode node = dataObject.get("payment_link");
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isTextual()) {
            return node.asText();
        }
        if (node.isObject()) {
            return text(node.get("id"));
        }
        return null;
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
}
