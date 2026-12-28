package com.edu.silva.payments.services;

import com.edu.silva.payments.client.StudyClient;
import com.edu.silva.payments.domain.dtos.CreateStudyCreditPurchaseRequest;
import com.edu.silva.payments.domain.dtos.StudyCreditConfirmRequest;
import com.edu.silva.payments.domain.dtos.StudyCreditPurchaseResponse;
import com.edu.silva.payments.domain.entities.StudyCreditPurchase;
import com.edu.silva.payments.domain.enums.StudyCreditPurchaseStatus;
import com.edu.silva.payments.exceptions.PaymentExceptions;
import com.edu.silva.payments.gateway.StripePaymentGateway;
import com.edu.silva.payments.gateway.StripePaymentGateway.CreatePaymentLinkCommand;
import com.edu.silva.payments.gateway.StripePaymentGateway.CreatedPaymentLink;
import com.edu.silva.payments.gateway.StripePaymentGateway.StripeWebhookEvent;
import com.edu.silva.payments.repositories.StudyCreditPurchaseRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Compra de crédito avulso de estudo (valor fixo em centavos, BRL) via Stripe Payment Link.
 * O crédito só é confirmado no study após pagamento e callback interno idempotente.
 */
@Service
public class StudyCreditService {

    private static final String CURRENCY_BRL = "BRL";
    private static final String PRODUCT_NAME = "Crédito de estudo";
    private static final String PRODUCT_DESCRIPTION = "Crédito avulso de estudo";

    private final StudyCreditPurchaseRepository repository;
    private final StripePaymentGateway stripeGateway;
    private final StudyClient studyClient;
    private final long creditAmountCents;

    public StudyCreditService(
            StudyCreditPurchaseRepository repository,
            StripePaymentGateway stripeGateway,
            StudyClient studyClient,
            @Value("${payments.study-credit-amount-cents:500}") long creditAmountCents
    ) {
        this.repository = repository;
        this.stripeGateway = stripeGateway;
        this.studyClient = studyClient;
        this.creditAmountCents = creditAmountCents;
    }

    public StudyCreditPurchaseResponse createPurchase(CreateStudyCreditPurchaseRequest request) {
        if (request == null || request.userId() == null) {
            throw new PaymentExceptions.BadRequestException("userId é obrigatório");
        }
        String returnUrl = validateReturnUrl(request.returnUrl());

        Optional<StudyCreditPurchase> pending = repository
                .findFirstByUserIdAndStatusOrderByCreatedDateDesc(
                        request.userId(), StudyCreditPurchaseStatus.PENDING);
        if (pending.isPresent()) {
            return StudyCreditPurchaseResponse.from(pending.get());
        }

        if (creditAmountCents <= 0) {
            throw new IllegalStateException("Valor do crédito de estudo inválido");
        }

        CreatedPaymentLink created = stripeGateway.createPaymentLink(new CreatePaymentLinkCommand(
                creditAmountCents,
                CURRENCY_BRL,
                PRODUCT_NAME,
                PRODUCT_DESCRIPTION,
                returnUrl
        ));

        StudyCreditPurchase purchase = new StudyCreditPurchase();
        purchase.setUserId(request.userId());
        purchase.setStripePaymentLinkId(created.stripePaymentLinkId());
        purchase.setUrl(created.url());
        purchase.setAmountCents(creditAmountCents);
        purchase.setCurrency(CURRENCY_BRL);
        purchase.setStatus(StudyCreditPurchaseStatus.PENDING);

        return StudyCreditPurchaseResponse.from(repository.saveAndFlush(purchase));
    }

    /**
     * Trata eventos de webhook cujo payment link pertence a uma compra de crédito de estudo.
     * Lança StudyCallbackException se o callback ao study falhar (evento não deve ser marcado processado).
     */
    public boolean handleWebhookEvent(
            StripeWebhookEvent event,
            String targetStatus,
            String stripePaymentLinkId
    ) {
        if (targetStatus == null || stripePaymentLinkId == null || stripePaymentLinkId.isBlank()) {
            return false;
        }
        Optional<StudyCreditPurchase> optionalPurchase = repository
                .findByStripePaymentLinkId(stripePaymentLinkId);
        if (optionalPurchase.isEmpty()) {
            return false;
        }
        StudyCreditPurchase purchase = optionalPurchase.get();
        if (StudyCreditPurchaseStatus.PAID.name().equals(targetStatus)) {
            handlePaidEvent(event, purchase);
        } else {
            handleClosedEvent(purchase, StudyCreditPurchaseStatus.valueOf(targetStatus));
        }
        return true;
    }

    public int expirePendingBefore(Instant cutoff) {
        if (cutoff == null) {
            throw new PaymentExceptions.BadRequestException("cutoff é obrigatório");
        }
        List<StudyCreditPurchase> stalePurchases = repository
                .findByStatusAndCreatedDateBefore(StudyCreditPurchaseStatus.PENDING, cutoff);
        int expired = 0;
        for (StudyCreditPurchase purchase : stalePurchases) {
            try {
                if (purchase.getStatus() != StudyCreditPurchaseStatus.PENDING) {
                    continue;
                }
                purchase.setStatus(StudyCreditPurchaseStatus.EXPIRED);
                repository.saveAndFlush(purchase);
                deactivateBestEffort(purchase.getStripePaymentLinkId());
                expired++;
            } catch (RuntimeException ignored) {
                // Mantém PENDING para nova tentativa no próximo ciclo.
            }
        }
        return expired;
    }

    private void handlePaidEvent(StripeWebhookEvent event, StudyCreditPurchase purchase) {
        if (!paidAmountMatches(event, purchase) || !paidCurrencyMatches(event, purchase)) {
            return;
        }
        if (purchase.getStatus() != StudyCreditPurchaseStatus.PAID) {
            purchase.setStatus(StudyCreditPurchaseStatus.PAID);
            if (purchase.getPaidAt() == null) {
                purchase.setPaidAt(Instant.now());
            }
            repository.saveAndFlush(purchase);
        }
        deactivateBestEffort(purchase.getStripePaymentLinkId());
        studyClient.confirmCreditPurchase(new StudyCreditConfirmRequest(
                purchase.getId(),
                purchase.getUserId(),
                purchase.getAmountCents(),
                purchase.getCurrency(),
                purchase.getPaidAt() == null ? null : purchase.getPaidAt().toString()
        ));
    }

    private void handleClosedEvent(StudyCreditPurchase purchase, StudyCreditPurchaseStatus newStatus) {
        if (purchase.getStatus() != StudyCreditPurchaseStatus.PENDING) {
            return;
        }
        purchase.setStatus(newStatus);
        repository.saveAndFlush(purchase);
        deactivateBestEffort(purchase.getStripePaymentLinkId());
    }

    private boolean paidAmountMatches(StripeWebhookEvent event, StudyCreditPurchase purchase) {
        return event.amountTotal() != null
                && purchase.getAmountCents() != null
                && event.amountTotal().equals(purchase.getAmountCents());
    }

    private boolean paidCurrencyMatches(StripeWebhookEvent event, StudyCreditPurchase purchase) {
        return event.currency() != null
                && CURRENCY_BRL.equalsIgnoreCase(event.currency().trim())
                && CURRENCY_BRL.equalsIgnoreCase(purchase.getCurrency());
    }

    private void deactivateBestEffort(String stripePaymentLinkId) {
        try {
            stripeGateway.deactivatePaymentLink(stripePaymentLinkId);
        } catch (RuntimeException ignored) {
            // Link pode já estar inativo no provedor; a transição local não depende disso.
        }
    }

    private String validateReturnUrl(String raw) {
        if (raw == null) {
            return null;
        }
        String returnUrl = raw.trim();
        if (returnUrl.isEmpty()) {
            return null;
        }
        if (returnUrl.length() > 2048) {
            throw new PaymentExceptions.BadRequestException("returnUrl excede 2048 caracteres");
        }
        try {
            URI uri = URI.create(returnUrl);
            String scheme = uri.getScheme();
            if (scheme == null
                    || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))
                    || uri.getHost() == null) {
                throw new PaymentExceptions.BadRequestException("returnUrl inválida");
            }
        } catch (IllegalArgumentException e) {
            throw new PaymentExceptions.BadRequestException("returnUrl inválida");
        }
        return returnUrl;
    }
}
