package com.edu.silva.payments.services;

import com.edu.silva.payments.client.BudgetsClient;
import com.edu.silva.payments.domain.dtos.BudgetPaymentCallbackRequest;
import com.edu.silva.payments.domain.dtos.CreatePaymentLinkRequest;
import com.edu.silva.payments.domain.dtos.PaymentLinkResponse;
import com.edu.silva.payments.domain.entities.PaymentLink;
import com.edu.silva.payments.domain.entities.PaymentWebhookEvent;
import com.edu.silva.payments.domain.enums.PaymentLinkStatus;
import com.edu.silva.payments.exceptions.PaymentExceptions;
import com.edu.silva.payments.gateway.StripePaymentGateway;
import com.edu.silva.payments.gateway.StripePaymentGateway.CreatedPaymentLink;
import com.edu.silva.payments.gateway.StripePaymentGateway.CreatePaymentLinkCommand;
import com.edu.silva.payments.gateway.StripePaymentGateway.StripeWebhookEvent;
import com.edu.silva.payments.repositories.PaymentLinkRepository;
import com.edu.silva.payments.repositories.PaymentWebhookEventRepository;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class PaymentService {

    private static final String CURRENCY_BRL = "BRL";
    private static final String DEFAULT_PRODUCT_NAME = "Orçamento";
    private static final String PRODUCT_DESCRIPTION = "Pagamento de orçamento";
    private static final String EVENT_COMPLETED = "checkout.session.completed";
    private static final String EVENT_ASYNC_SUCCEEDED = "checkout.session.async_payment_succeeded";
    private static final String EVENT_ASYNC_FAILED = "checkout.session.async_payment_failed";
    private static final String EVENT_EXPIRED = "checkout.session.expired";

    private final PaymentLinkRepository paymentLinkRepository;
    private final PaymentWebhookEventRepository webhookEventRepository;
    private final StripePaymentGateway stripeGateway;
    private final BudgetsClient budgetsClient;
    private final SubscriptionService subscriptionService;
    private final ConnectService connectService;
    private final PaymentFeeCalculator feeCalculator;
    private final StudyCreditService studyCreditService;

    public PaymentService(
            PaymentLinkRepository paymentLinkRepository,
            PaymentWebhookEventRepository webhookEventRepository,
            StripePaymentGateway stripeGateway,
            BudgetsClient budgetsClient,
            SubscriptionService subscriptionService,
            ConnectService connectService,
            PaymentFeeCalculator feeCalculator,
            StudyCreditService studyCreditService
    ) {
        this.paymentLinkRepository = paymentLinkRepository;
        this.webhookEventRepository = webhookEventRepository;
        this.stripeGateway = stripeGateway;
        this.budgetsClient = budgetsClient;
        this.subscriptionService = subscriptionService;
        this.connectService = connectService;
        this.feeCalculator = feeCalculator;
        this.studyCreditService = studyCreditService;
    }

    public PaymentLinkResponse createPaymentLink(CreatePaymentLinkRequest request) {
        ValidatedRequest validated = validate(request);

        if (paymentLinkRepository.findFirstByBudgetIdAndUserIdAndStatusOrderByCreatedDateDesc(
                validated.budgetId(), validated.userId(), PaymentLinkStatus.PAID).isPresent()) {
            throw new PaymentExceptions.ConflictException("Orçamento já possui pagamento confirmado");
        }

        var active = paymentLinkRepository.findFirstByBudgetIdAndUserIdAndStatusOrderByCreatedDateDesc(
                validated.budgetId(), validated.userId(), PaymentLinkStatus.ACTIVE);
        if (active.isPresent()) {
            return PaymentLinkResponse.from(active.get());
        }

        String stripeAccountId = connectService.requireReadyStripeAccountId(validated.userId());
        PaymentFeeCalculator.PaymentFeeQuote quote = feeCalculator.quote(validated.amountCents());

        List<PaymentLink> previousLinks = paymentLinkRepository.findByBudgetIdAndUserIdAndStatusIn(
                validated.budgetId(), validated.userId(),
                List.of(PaymentLinkStatus.CANCELED, PaymentLinkStatus.EXPIRED));
        for (PaymentLink previous : previousLinks) {
            deactivateBestEffort(previous.getStripePaymentLinkId());
        }

        CreatedPaymentLink created = stripeGateway.createPaymentLink(new CreatePaymentLinkCommand(
                quote.totalAmountCents(),
                quote.baseAmountCents(),
                quote.feeAmountCents(),
                CURRENCY_BRL,
                validated.productName(),
                PRODUCT_DESCRIPTION,
                validated.returnUrl(),
                stripeAccountId,
                validated.budgetId().toString(),
                validated.userId().toString()
        ));

        PaymentLink link = new PaymentLink();
        link.setBudgetId(validated.budgetId());
        link.setUserId(validated.userId());
        link.setApprovalToken(validated.approvalToken());
        link.setClientName(validated.clientName());
        link.setClientEmail(validated.clientEmail());
        link.setStripePaymentLinkId(created.stripePaymentLinkId());
        link.setUrl(created.url());
        link.setAmountCents(quote.totalAmountCents());
        link.setBaseAmountCents(quote.baseAmountCents());
        link.setFeeAmountCents(quote.feeAmountCents());
        link.setStripeAccountId(stripeAccountId);
        link.setCurrency(CURRENCY_BRL);
        link.setStatus(PaymentLinkStatus.ACTIVE);

        return PaymentLinkResponse.from(paymentLinkRepository.saveAndFlush(link));
    }

    public PaymentLinkResponse getCurrentPaymentLink(UUID budgetId, UUID userId) {
        if (budgetId == null || userId == null) {
            throw new PaymentExceptions.BadRequestException("budgetId e userId são obrigatórios");
        }
        return paymentLinkRepository
                .findFirstByBudgetIdAndUserIdOrderByCreatedDateDesc(budgetId, userId)
                .map(PaymentLinkResponse::from)
                .orElseThrow(() -> new PaymentExceptions.NotFoundException(
                        "Nenhum link de pagamento encontrado para o orçamento"));
    }

    public void handleWebhook(String payload, String signatureHeader) {
        StripeWebhookEvent event = stripeGateway.verifyAndParseWebhook(payload, signatureHeader);
        if (event.eventId() == null || event.eventId().isBlank()
                || event.eventType() == null || event.eventType().isBlank()) {
            throw new PaymentExceptions.InvalidWebhookPayloadException(
                    "Evento de webhook inválido");
        }

        if (webhookEventRepository.existsById(event.eventId())) {
            return;
        }

        if (subscriptionService.handlesEvent(event)) {
            subscriptionService.handleSubscriptionWebhook(event);
            recordProcessed(event);
            return;
        }

        processPaymentEvent(event);
        recordProcessed(event);
    }

    public void handleConnectWebhook(String payload, String signatureHeader) {
        StripeWebhookEvent event = stripeGateway.verifyAndParseConnectWebhook(payload, signatureHeader);
        if (event.eventId() == null || event.eventId().isBlank()
                || event.eventType() == null || event.eventType().isBlank()) {
            throw new PaymentExceptions.InvalidWebhookPayloadException(
                    "Evento de webhook inválido");
        }

        if (webhookEventRepository.existsById(event.eventId())) {
            return;
        }

        if (event.eventType().startsWith("account.")) {
            connectService.syncFromWebhook(event);
            recordProcessed(event);
            return;
        }

        processPaymentEvent(event);
        recordProcessed(event);
    }

    private void processPaymentEvent(StripeWebhookEvent event) {
        String targetStatus = resolveTargetStatus(event);
        if (targetStatus == null || event.stripePaymentLinkId() == null
                || event.stripePaymentLinkId().isBlank()) {
            return;
        }

        var optionalLink = paymentLinkRepository.findByStripePaymentLinkId(event.stripePaymentLinkId());
        if (optionalLink.isEmpty()) {
            // Pode ser uma compra de crédito avulso de estudo (Payment Link próprio).
            studyCreditService.handleWebhookEvent(event, targetStatus, event.stripePaymentLinkId());
            return;
        }

        PaymentLink link = optionalLink.get();
        if (!accountMatches(link, event)) {
            return;
        }
        if (PaymentLinkStatus.PAID.name().equals(targetStatus)) {
            handlePaidEvent(event, link);
        } else {
            handleClosedEvent(link, PaymentLinkStatus.valueOf(targetStatus));
        }
    }

    private boolean accountMatches(PaymentLink link, StripeWebhookEvent event) {
        // Destination charges geram eventos na conta da plataforma, sem "account";
        // eventos Connect ainda precisam bater com a conta de destino do link.
        String eventAccount = trimToNull(event.connectedAccountId());
        if (eventAccount == null) {
            return true;
        }
        return java.util.Objects.equals(trimToNull(link.getStripeAccountId()), eventAccount);
    }

    public int expireActiveLinksBefore(Instant cutoff) {
        if (cutoff == null) {
            throw new PaymentExceptions.BadRequestException("cutoff é obrigatório");
        }
        List<PaymentLink> staleLinks = paymentLinkRepository
                .findByStatusAndCreatedDateBefore(PaymentLinkStatus.ACTIVE, cutoff);
        int expired = 0;
        for (PaymentLink link : staleLinks) {
            try {
                if (expireSingleLink(link)) {
                    expired++;
                }
            } catch (RuntimeException ignored) {
                // Mantém o link ACTIVE para nova tentativa no próximo ciclo.
            }
        }
        expired += studyCreditService.expirePendingBefore(cutoff);
        return expired;
    }

    private String resolveTargetStatus(StripeWebhookEvent event) {
        if (EVENT_ASYNC_SUCCEEDED.equals(event.eventType())
                || (EVENT_COMPLETED.equals(event.eventType())
                && "paid".equalsIgnoreCase(event.paymentStatus()))) {
            return PaymentLinkStatus.PAID.name();
        }
        if (EVENT_EXPIRED.equals(event.eventType())) {
            return PaymentLinkStatus.EXPIRED.name();
        }
        if (EVENT_ASYNC_FAILED.equals(event.eventType())) {
            return PaymentLinkStatus.CANCELED.name();
        }
        return null;
    }

    private void handlePaidEvent(StripeWebhookEvent event, PaymentLink link) {
        if (!amountMatches(link, event) || !currencyMatches(link, event)) {
            return;
        }
        if (link.getStatus() != PaymentLinkStatus.PAID) {
            link.setStatus(PaymentLinkStatus.PAID);
            if (link.getPaidAt() == null) {
                link.setPaidAt(Instant.now());
            }
            paymentLinkRepository.saveAndFlush(link);
        }
        deactivateBestEffort(link.getStripePaymentLinkId());
        budgetsClient.notifyPaymentStatus(new BudgetPaymentCallbackRequest(
                link.getBudgetId(),
                link.getStripePaymentLinkId(),
                PaymentLinkStatus.PAID.name(),
                link.getPaidAt().toString()
        ));
    }

    private void handleClosedEvent(PaymentLink link, PaymentLinkStatus newStatus) {
        if (link.getStatus() != PaymentLinkStatus.ACTIVE) {
            return;
        }
        budgetsClient.notifyPaymentStatus(new BudgetPaymentCallbackRequest(
                link.getBudgetId(),
                link.getStripePaymentLinkId(),
                newStatus.name(),
                null
        ));
        link.setStatus(newStatus);
        paymentLinkRepository.saveAndFlush(link);
        deactivateBestEffort(link.getStripePaymentLinkId());
    }

    private boolean expireSingleLink(PaymentLink link) {
        if (link.getStatus() != PaymentLinkStatus.ACTIVE) {
            return false;
        }
        budgetsClient.notifyPaymentStatus(new BudgetPaymentCallbackRequest(
                link.getBudgetId(),
                link.getStripePaymentLinkId(),
                PaymentLinkStatus.EXPIRED.name(),
                null
        ));
        link.setStatus(PaymentLinkStatus.EXPIRED);
        paymentLinkRepository.saveAndFlush(link);
        deactivateBestEffort(link.getStripePaymentLinkId());
        return true;
    }

    private boolean amountMatches(PaymentLink link, StripeWebhookEvent event) {
        return event.amountTotal() == null || event.amountTotal().equals(link.getAmountCents());
    }

    private boolean currencyMatches(PaymentLink link, StripeWebhookEvent event) {
        return event.currency() == null
                || event.currency().equalsIgnoreCase(link.getCurrency());
    }

    private void recordProcessed(StripeWebhookEvent event) {
        webhookEventRepository.saveAndFlush(new PaymentWebhookEvent(event.eventId(), event.eventType()));
    }

    private void deactivateBestEffort(String stripePaymentLinkId) {
        try {
            stripeGateway.deactivatePaymentLink(stripePaymentLinkId);
        } catch (RuntimeException ignored) {
            // Link antigo pode já estar inativo no provedor; a criação do novo não depende disso.
        }
    }

    private ValidatedRequest validate(CreatePaymentLinkRequest request) {
        if (request == null) {
            throw new PaymentExceptions.BadRequestException("Requisição inválida");
        }
        if (request.budgetId() == null || request.userId() == null) {
            throw new PaymentExceptions.BadRequestException("budgetId e userId são obrigatórios");
        }
        if (request.amountCents() == null || request.amountCents() <= 0) {
            throw new PaymentExceptions.BadRequestException("amountCents deve ser maior que zero");
        }
        if (request.currency() == null || request.currency().isBlank()) {
            throw new PaymentExceptions.BadRequestException("currency é obrigatória");
        }
        String currency = request.currency().trim().toUpperCase(Locale.ROOT);
        if (!CURRENCY_BRL.equals(currency)) {
            throw new PaymentExceptions.BadRequestException("Moeda não suportada: apenas BRL");
        }

        String clientName = trimToNull(request.clientName());
        if (clientName != null && clientName.length() > 255) {
            throw new PaymentExceptions.BadRequestException("clientName excede 255 caracteres");
        }
        String clientEmail = trimToNull(request.clientEmail());
        if (clientEmail != null && clientEmail.length() > 255) {
            throw new PaymentExceptions.BadRequestException("clientEmail excede 255 caracteres");
        }
        String description = trimToNull(request.description());
        if (description != null && description.length() > 250) {
            throw new PaymentExceptions.BadRequestException("description excede 250 caracteres");
        }
        String returnUrl = trimToNull(request.returnUrl());
        if (returnUrl != null) {
            if (returnUrl.length() > 2048) {
                throw new PaymentExceptions.BadRequestException("returnUrl excede 2048 caracteres");
            }
            try {
                URI uri = URI.create(returnUrl);
                String scheme = uri.getScheme();
                if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))
                        || uri.getHost() == null) {
                    throw new PaymentExceptions.BadRequestException("returnUrl inválida");
                }
            } catch (IllegalArgumentException e) {
                throw new PaymentExceptions.BadRequestException("returnUrl inválida");
            }
        }

        return new ValidatedRequest(
                request.budgetId(),
                request.userId(),
                request.approvalToken(),
                clientName,
                clientEmail,
                request.amountCents(),
                currency,
                description == null ? DEFAULT_PRODUCT_NAME : description,
                returnUrl
        );
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private record ValidatedRequest(
            UUID budgetId,
            UUID userId,
            UUID approvalToken,
            String clientName,
            String clientEmail,
            Long amountCents,
            String currency,
            String productName,
            String returnUrl
    ) {
    }
}
