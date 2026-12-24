package com.edu.silva.payments.services;

import com.edu.silva.payments.client.UserProfile;
import com.edu.silva.payments.client.UsersClient;
import com.edu.silva.payments.domain.dtos.AdminRefundResponse;
import com.edu.silva.payments.domain.dtos.AdminSubscriptionListResponse;
import com.edu.silva.payments.domain.dtos.AdminSubscriptionResponse;
import com.edu.silva.payments.domain.dtos.CheckoutRequest;
import com.edu.silva.payments.domain.dtos.CheckoutSessionResponse;
import com.edu.silva.payments.domain.dtos.PlanPriceResponse;
import com.edu.silva.payments.domain.dtos.PlanResponse;
import com.edu.silva.payments.domain.dtos.PortalSessionResponse;
import com.edu.silva.payments.domain.dtos.SubscriptionMeResponse;
import com.edu.silva.payments.domain.dtos.SubscriptionSummaryResponse;
import com.edu.silva.payments.domain.entities.Plan;
import com.edu.silva.payments.domain.entities.StripeCustomer;
import com.edu.silva.payments.domain.entities.Subscription;
import com.edu.silva.payments.domain.enums.PlanCode;
import com.edu.silva.payments.domain.enums.SubscriptionCycle;
import com.edu.silva.payments.domain.enums.SubscriptionStatus;
import com.edu.silva.payments.exceptions.PaymentExceptions;
import com.edu.silva.payments.gateway.StripePaymentGateway;
import com.edu.silva.payments.gateway.StripePaymentGateway.CreateCheckoutSessionCommand;
import com.edu.silva.payments.gateway.StripePaymentGateway.CreateCustomerCommand;
import com.edu.silva.payments.gateway.StripePaymentGateway.CreatedCheckoutSession;
import com.edu.silva.payments.gateway.StripePaymentGateway.CreatedCustomer;
import com.edu.silva.payments.gateway.StripePaymentGateway.CreatedPortalSession;
import com.edu.silva.payments.gateway.StripePaymentGateway.StripeRefund;
import com.edu.silva.payments.gateway.StripePaymentGateway.StripeSubscriptionState;
import com.edu.silva.payments.gateway.StripePaymentGateway.StripeWebhookEvent;
import com.edu.silva.payments.infra.config.SubscriptionSettings;
import com.edu.silva.payments.repositories.PlanRepository;
import com.edu.silva.payments.repositories.StripeCustomerRepository;
import com.edu.silva.payments.repositories.SubscriptionRepository;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
public class SubscriptionService {

    private static final String CURRENCY_BRL = "BRL";
    private static final String EVENT_CHECKOUT_COMPLETED = "checkout.session.completed";
    private static final String EVENT_CHECKOUT_EXPIRED = "checkout.session.expired";
    private static final String EVENT_SUBSCRIPTION_CREATED = "customer.subscription.created";
    private static final String EVENT_SUBSCRIPTION_UPDATED = "customer.subscription.updated";
    private static final String EVENT_SUBSCRIPTION_DELETED = "customer.subscription.deleted";
    private static final String EVENT_INVOICE_PAID = "invoice.paid";
    private static final String EVENT_INVOICE_PAYMENT_FAILED = "invoice.payment_failed";
    private static final Set<String> SUBSCRIPTION_EVENT_TYPES = Set.of(
            EVENT_CHECKOUT_COMPLETED,
            EVENT_CHECKOUT_EXPIRED,
            EVENT_SUBSCRIPTION_CREATED,
            EVENT_SUBSCRIPTION_UPDATED,
            EVENT_SUBSCRIPTION_DELETED,
            EVENT_INVOICE_PAID,
            EVENT_INVOICE_PAYMENT_FAILED
    );

    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MIN_PAGE_SIZE = 1;
    private static final int MAX_PAGE_SIZE = 100;

    private final SubscriptionRepository subscriptionRepository;
    private final PlanRepository planRepository;
    private final StripeCustomerRepository stripeCustomerRepository;
    private final EntitlementService entitlementService;
    private final StripePaymentGateway stripeGateway;
    private final SubscriptionSettings settings;
    private final UsersClient usersClient;
    private final Clock clock;

    public SubscriptionService(
            SubscriptionRepository subscriptionRepository,
            PlanRepository planRepository,
            StripeCustomerRepository stripeCustomerRepository,
            EntitlementService entitlementService,
            StripePaymentGateway stripeGateway,
            SubscriptionSettings settings,
            UsersClient usersClient,
            Clock clock
    ) {
        this.subscriptionRepository = subscriptionRepository;
        this.planRepository = planRepository;
        this.stripeCustomerRepository = stripeCustomerRepository;
        this.entitlementService = entitlementService;
        this.stripeGateway = stripeGateway;
        this.settings = settings;
        this.usersClient = usersClient;
        this.clock = clock;
    }

    // ------------------------------------------------------------------
    // Catálogo / checkout / portal / me
    // ------------------------------------------------------------------

    public List<PlanResponse> listPlans() {
        List<Plan> plans = planRepository.findByActiveTrueOrderBySortOrderAsc();
        List<PlanResponse> responses = new ArrayList<>();
        if (plans == null) {
            return responses;
        }
        for (Plan plan : plans) {
            responses.add(new PlanResponse(
                    plan.getCode(),
                    plan.getName(),
                    plan.getDescription(),
                    plan.getTrialDays(),
                    parseEntitledApps(plan.getEntitledApps()),
                    pricesOf(plan)
            ));
        }
        return responses;
    }

    @Transactional
    public CheckoutSessionResponse createCheckout(UUID userId, CheckoutRequest request) {
        ValidatedCheckout validated = validateCheckout(request);
        PlanCode planCode = validated.planCode();
        SubscriptionCycle cycle = validated.cycle();

        Plan plan = planRepository.findById(planCode.name())
                .filter(p -> Boolean.TRUE.equals(p.getActive()))
                .orElseThrow(() -> new PaymentExceptions.BadRequestException("Plano indisponível"));
        String priceId = settings.priceId(planCode, cycle);
        if (priceId == null) {
            throw new PaymentExceptions.PaymentGatewayNotConfiguredException(
                    "Preço do plano não configurado para o ciclo informado");
        }

        Instant now = clock.instant();
        List<Subscription> subscriptions =
                subscriptionRepository.findByUserIdOrderByCreatedDateDesc(userId);
        for (Subscription existing : subscriptions == null ? List.<Subscription>of() : subscriptions) {
            SubscriptionStatus effective = EntitlementService.effectiveStatus(existing, now);
            if (effective == SubscriptionStatus.TRIALING
                    || effective == SubscriptionStatus.ACTIVE
                    || effective == SubscriptionStatus.GRACE) {
                throw new PaymentExceptions.ConflictException("Usuário já possui assinatura ativa");
            }
            if (existing.getStatus() == SubscriptionStatus.PENDING) {
                if (existing.getCheckoutExpiresAt() != null
                        && existing.getCheckoutExpiresAt().isAfter(now)) {
                    throw new PaymentExceptions.ConflictException("Usuário já possui checkout pendente");
                }
                existing.setStatus(SubscriptionStatus.CANCELED);
                subscriptionRepository.save(existing);
            }
        }

        String customerId = resolveOrCreateCustomer(userId);
        Map<String, String> metadata = new LinkedHashMap<>();
        metadata.put("userId", userId.toString());
        metadata.put("planCode", planCode.name());
        metadata.put("cycle", cycle.name());
        Integer trialDays = plan.getTrialDays() != null && plan.getTrialDays() > 0
                ? plan.getTrialDays() : null;

        CreatedCheckoutSession session;
        try {
            session = stripeGateway.createCheckoutSession(new CreateCheckoutSessionCommand(
                    customerId,
                    priceId,
                    settings.successUrl(planCode),
                    settings.cancelUrl(planCode),
                    trialDays,
                    metadata,
                    userId.toString()
            ));
        } catch (PaymentExceptions.PaymentGatewayNotConfiguredException
                 | PaymentExceptions.PaymentGatewayException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new PaymentExceptions.PaymentGatewayException(
                    "Falha ao criar sessão de checkout no provedor de pagamento");
        }
        if (session == null || session.sessionId() == null || session.sessionId().isBlank()
                || session.url() == null || session.url().isBlank()) {
            throw new PaymentExceptions.PaymentGatewayException(
                    "Resposta inválida do provedor de pagamento");
        }

        Instant expiresAt = session.expiresAt() != null
                ? session.expiresAt() : now.plus(Duration.ofHours(24));

        Subscription subscription = new Subscription();
        subscription.setUserId(userId);
        subscription.setPlanCode(planCode.name());
        subscription.setCycle(cycle);
        subscription.setStatus(SubscriptionStatus.PENDING);
        subscription.setStripeCustomerId(customerId);
        subscription.setStripeCheckoutSessionId(session.sessionId());
        subscription.setCheckoutExpiresAt(expiresAt);
        subscriptionRepository.saveAndFlush(subscription);

        return new CheckoutSessionResponse(session.sessionId(), session.url());
    }

    public PortalSessionResponse openPortal(UUID userId) {
        StripeCustomer mapping = stripeCustomerRepository.findByUserId(userId)
                .orElseThrow(() -> new PaymentExceptions.NotFoundException(
                        "Nenhum cliente de pagamento encontrado para o usuário"));
        CreatedPortalSession session = stripeGateway.createPortalSession(
                mapping.getStripeCustomerId(), settings.portalReturnUrl());
        if (session == null || session.url() == null || session.url().isBlank()) {
            throw new PaymentExceptions.PaymentGatewayException(
                    "Resposta inválida do provedor de pagamento");
        }
        return new PortalSessionResponse(session.url());
    }

    public SubscriptionMeResponse getMySubscription(UUID userId, boolean admin) {
        Instant now = clock.instant();
        List<Subscription> subscriptions =
                subscriptionRepository.findByUserIdOrderByCreatedDateDesc(userId);
        SubscriptionSummaryResponse summary = null;
        if (subscriptions != null && !subscriptions.isEmpty()) {
            summary = toSummary(subscriptions.get(0), now);
        }
        Map<String, com.edu.silva.payments.domain.dtos.AppEntitlement> apps =
                entitlementService.computeForUser(userId, admin);
        return new SubscriptionMeResponse(userId, admin, summary, apps);
    }

    // ------------------------------------------------------------------
    // ADMIN
    // ------------------------------------------------------------------

    public AdminSubscriptionListResponse listAdmin(
            Integer pageParam,
            Integer sizeParam,
            String statusParam,
            String planCodeParam,
            String cycleParam,
            UUID userId
    ) {
        int page = pageParam == null ? 0 : pageParam;
        if (page < 0) {
            throw new PaymentExceptions.BadRequestException("page deve ser maior ou igual a zero");
        }
        int requestedSize = sizeParam == null ? DEFAULT_PAGE_SIZE : sizeParam;
        int size = Math.max(MIN_PAGE_SIZE, Math.min(MAX_PAGE_SIZE, requestedSize));

        SubscriptionStatus statusFilter = null;
        if (statusParam != null && !statusParam.isBlank()) {
            try {
                statusFilter = SubscriptionStatus.valueOf(statusParam.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new PaymentExceptions.BadRequestException("status inválido");
            }
        }
        String planFilter = null;
        if (planCodeParam != null && !planCodeParam.isBlank()) {
            PlanCode parsed = PlanCode.parse(planCodeParam);
            if (parsed == null) {
                throw new PaymentExceptions.BadRequestException("planCode inválido");
            }
            planFilter = parsed.name();
        }
        SubscriptionCycle cycleFilter = null;
        if (cycleParam != null && !cycleParam.isBlank()) {
            cycleFilter = SubscriptionCycle.parse(cycleParam);
            if (cycleFilter == null) {
                throw new PaymentExceptions.BadRequestException("cycle inválido");
            }
        }

        final String planFilterFinal = planFilter;
        final SubscriptionCycle cycleFilterFinal = cycleFilter;
        Specification<Subscription> spec = (root, query, cb) -> cb.conjunction();
        if (planFilterFinal != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("planCode"), planFilterFinal));
        }
        if (cycleFilterFinal != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("cycle"), cycleFilterFinal));
        }
        if (userId != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("userId"), userId));
        }

        List<Subscription> found = subscriptionRepository.findAll(
                spec, Sort.by(Sort.Direction.DESC, "createdDate"));
        Instant now = clock.instant();
        final SubscriptionStatus statusFilterFinal = statusFilter;
        List<Subscription> filtered = new ArrayList<>();
        if (found != null) {
            for (Subscription subscription : found) {
                if (statusFilterFinal != null
                        && EntitlementService.effectiveStatus(subscription, now) != statusFilterFinal) {
                    continue;
                }
                filtered.add(subscription);
            }
        }

        long total = filtered.size();
        int from = (int) Math.min((long) page * size, total);
        int to = (int) Math.min((long) from + size, total);
        List<Subscription> pageItems = filtered.subList(from, to);

        Map<String, String> planNames = planNames();
        Set<UUID> userIds = new LinkedHashSet<>();
        for (Subscription subscription : pageItems) {
            if (subscription.getUserId() != null) {
                userIds.add(subscription.getUserId());
            }
        }
        Map<UUID, UserProfile> profiles = profilesBestEffort(userIds);

        List<AdminSubscriptionResponse> items = new ArrayList<>();
        for (Subscription subscription : pageItems) {
            items.add(toAdminResponse(subscription, profiles.get(subscription.getUserId()),
                    planNames, now));
        }
        return new AdminSubscriptionListResponse(total, page, size, items);
    }

    @Transactional
    public AdminSubscriptionResponse cancelSubscription(UUID subscriptionId, Boolean atPeriodEnd) {
        if (atPeriodEnd == null) {
            throw new PaymentExceptions.BadRequestException("atPeriodEnd é obrigatório");
        }
        Subscription subscription = findOrThrow(subscriptionId);
        Instant now = clock.instant();
        if (EntitlementService.effectiveStatus(subscription, now) == SubscriptionStatus.CANCELED) {
            throw new PaymentExceptions.ConflictException("Assinatura já está cancelada");
        }

        String stripeSubscriptionId = subscription.getStripeSubscriptionId();
        if (stripeSubscriptionId == null || stripeSubscriptionId.isBlank()) {
            if (subscription.getStatus() != SubscriptionStatus.PENDING) {
                throw new PaymentExceptions.ConflictException("Assinatura sem vínculo com o Stripe");
            }
            subscription.setStatus(SubscriptionStatus.CANCELED);
            subscription.setCancelAtPeriodEnd(Boolean.TRUE.equals(atPeriodEnd));
            subscription.setGraceUntil(null);
            subscriptionRepository.saveAndFlush(subscription);
            if (subscription.getStripeCheckoutSessionId() != null
                    && !subscription.getStripeCheckoutSessionId().isBlank()) {
                try {
                    stripeGateway.expireCheckoutSession(subscription.getStripeCheckoutSessionId());
                } catch (RuntimeException ignored) {
                    // Best-effort: a sessão expira sozinha no Stripe.
                }
            }
            return adminResponseFor(subscription, now);
        }

        if (Boolean.TRUE.equals(atPeriodEnd)) {
            StripeSubscriptionState state =
                    stripeGateway.updateCancelAtPeriodEnd(stripeSubscriptionId, true);
            if (state != null) {
                applyStripeState(subscription, state, now);
            } else {
                subscription.setCancelAtPeriodEnd(true);
            }
        } else {
            StripeSubscriptionState state =
                    stripeGateway.cancelSubscription(stripeSubscriptionId);
            if (state != null) {
                applyStripeState(subscription, state, now);
            }
            subscription.setStatus(SubscriptionStatus.CANCELED);
            subscription.setCancelAtPeriodEnd(false);
            subscription.setGraceUntil(null);
        }
        subscriptionRepository.saveAndFlush(subscription);
        return adminResponseFor(subscription, now);
    }

    public AdminRefundResponse refundSubscription(UUID subscriptionId) {
        Subscription subscription = findOrThrow(subscriptionId);
        String stripeSubscriptionId = subscription.getStripeSubscriptionId();
        if (stripeSubscriptionId == null || stripeSubscriptionId.isBlank()) {
            throw new PaymentExceptions.ConflictException("Assinatura sem vínculo com o Stripe");
        }
        Optional<StripeRefund> refund = stripeGateway.refundLatestCharge(stripeSubscriptionId);
        if (refund == null || refund.isEmpty()) {
            throw new PaymentExceptions.ConflictException(
                    "Nenhuma cobrança paga encontrada para reembolso");
        }
        StripeRefund value = refund.get();
        return new AdminRefundResponse(
                value.refundId(),
                value.chargeId(),
                value.paymentIntentId(),
                value.amountCents(),
                value.currency(),
                value.status()
        );
    }

    @Transactional
    public AdminSubscriptionResponse resyncSubscription(UUID subscriptionId) {
        Subscription subscription = findOrThrow(subscriptionId);
        String stripeSubscriptionId = subscription.getStripeSubscriptionId();
        if (stripeSubscriptionId == null || stripeSubscriptionId.isBlank()) {
            throw new PaymentExceptions.ConflictException("Assinatura sem vínculo com o Stripe");
        }
        StripeSubscriptionState state = stripeGateway.retrieveSubscription(stripeSubscriptionId);
        if (state == null) {
            throw new PaymentExceptions.PaymentGatewayException(
                    "Resposta inválida do provedor de pagamento");
        }
        Instant now = clock.instant();
        applyStripeState(subscription, state, now);
        upsertCustomerMapping(subscription.getUserId(), subscription.getStripeCustomerId());
        subscriptionRepository.saveAndFlush(subscription);
        return adminResponseFor(subscription, now);
    }

    // ------------------------------------------------------------------
    // Webhook
    // ------------------------------------------------------------------

    public boolean handlesEvent(StripeWebhookEvent event) {
        if (event == null || event.eventType() == null) {
            return false;
        }
        String type = event.eventType();
        if (!SUBSCRIPTION_EVENT_TYPES.contains(type)) {
            return false;
        }
        if (EVENT_CHECKOUT_COMPLETED.equals(type)) {
            return hasText(event.subscriptionId());
        }
        if (EVENT_CHECKOUT_EXPIRED.equals(type)) {
            if (hasText(event.stripePaymentLinkId())) {
                return false;
            }
            return hasText(event.checkoutSessionId());
        }
        return true;
    }

    @Transactional
    public void handleSubscriptionWebhook(StripeWebhookEvent event) {
        if (event == null || event.eventType() == null) {
            return;
        }
        String type = event.eventType();
        Instant now = clock.instant();

        if (EVENT_CHECKOUT_EXPIRED.equals(type)) {
            String checkoutSessionId = event.checkoutSessionId();
            if (hasText(checkoutSessionId)) {
                Optional<Subscription> pending =
                        subscriptionRepository.findByStripeCheckoutSessionId(checkoutSessionId);
                if (pending.isPresent()) {
                    Subscription subscription = pending.get();
                    if (subscription.getStatus() == SubscriptionStatus.PENDING
                            && !hasText(subscription.getStripeSubscriptionId())) {
                        subscription.setStatus(SubscriptionStatus.CANCELED);
                        subscription.setCancelAtPeriodEnd(false);
                        subscriptionRepository.saveAndFlush(subscription);
                    }
                    return;
                }
            }
            if (!hasText(event.subscriptionId())) {
                return;
            }
        }

        String stripeSubscriptionId = event.subscriptionId();
        if (!hasText(stripeSubscriptionId)) {
            return;
        }

        StripeSubscriptionState state = stripeGateway.retrieveSubscription(stripeSubscriptionId);
        if (state == null) {
            throw new PaymentExceptions.PaymentGatewayException(
                    "Resposta inválida do provedor de pagamento");
        }

        Optional<Subscription> located =
                subscriptionRepository.findByStripeSubscriptionId(stripeSubscriptionId);
        if (located.isEmpty() && hasText(event.checkoutSessionId())) {
            located = subscriptionRepository.findByStripeCheckoutSessionId(event.checkoutSessionId());
        }

        Subscription subscription;
        if (located.isPresent()) {
            subscription = located.get();
        } else {
            subscription = buildFromEvent(event, state, now);
            if (subscription == null) {
                return;
            }
        }

        if (!hasText(subscription.getStripeSubscriptionId())) {
            subscription.setStripeSubscriptionId(stripeSubscriptionId);
        }
        applyStripeState(subscription, state, now);
        upsertCustomerMapping(subscription.getUserId(), subscription.getStripeCustomerId());
        subscriptionRepository.saveAndFlush(subscription);
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private Subscription buildFromEvent(
            StripeWebhookEvent event,
            StripeSubscriptionState state,
            Instant now
    ) {
        UUID userId = resolveUserId(event, state);
        if (userId == null) {
            return null;
        }
        String planCodeValue = firstNonBlank(
                metadataValue(state, "planCode"), event.metadataPlanCode());
        PlanCode planCode = PlanCode.parse(planCodeValue);
        if (planCode == null) {
            planCode = settings.planForPriceId(state.priceId());
        }
        if (planCode == null) {
            return null;
        }
        String cycleValue = firstNonBlank(metadataValue(state, "cycle"), event.metadataCycle());
        SubscriptionCycle cycle = SubscriptionCycle.parse(cycleValue);
        if (cycle == null) {
            cycle = settings.cycleForPriceId(state.priceId());
        }
        if (cycle == null) {
            cycle = SubscriptionCycle.MONTHLY;
        }

        // Reaproveita checkout PENDING ainda não vinculado (evento de assinatura
        // pode chegar antes de checkout.session.completed).
        List<Subscription> existing = subscriptionRepository
                .findByUserIdOrderByCreatedDateDesc(userId);
        if (existing != null) {
            for (Subscription candidate : existing) {
                if (candidate.getStatus() == SubscriptionStatus.PENDING
                        && !hasText(candidate.getStripeSubscriptionId())
                        && planCode.name().equals(candidate.getPlanCode())
                        && candidate.getCycle() == cycle) {
                    return candidate;
                }
            }
        }

        Subscription subscription = new Subscription();
        subscription.setUserId(userId);
        subscription.setPlanCode(planCode.name());
        subscription.setCycle(cycle);
        subscription.setStatus(SubscriptionStatus.PENDING);
        return subscription;
    }

    private UUID resolveUserId(StripeWebhookEvent event, StripeSubscriptionState state) {
        String metadataUserId = firstNonBlank(
                metadataValue(state, "userId"), event.metadataUserId());
        UUID parsed = parseUuid(metadataUserId);
        if (parsed != null) {
            return parsed;
        }
        String customerId = firstNonBlank(state.customerId(), event.customerId());
        if (hasText(customerId)) {
            return stripeCustomerRepository.findByStripeCustomerId(customerId)
                    .map(StripeCustomer::getUserId)
                    .orElse(null);
        }
        return null;
    }

    private void applyStripeState(Subscription subscription, StripeSubscriptionState state, Instant now) {
        String normalized = state.status() == null
                ? "" : state.status().trim().toLowerCase(Locale.ROOT);
        if (hasText(state.subscriptionId())) {
            subscription.setStripeSubscriptionId(state.subscriptionId());
        }
        if (hasText(state.customerId())) {
            subscription.setStripeCustomerId(state.customerId());
        }
        subscription.setStripeStatus(normalized.isEmpty() ? null : normalized);
        if (state.currentPeriodStart() != null) {
            subscription.setCurrentPeriodStart(state.currentPeriodStart());
        }
        if (state.currentPeriodEnd() != null) {
            subscription.setCurrentPeriodEnd(state.currentPeriodEnd());
        }
        subscription.setCancelAtPeriodEnd(state.cancelAtPeriodEnd());
        subscription.setTrialEnd(state.trialEnd());

        switch (normalized) {
            case "trialing" -> {
                subscription.setStatus(SubscriptionStatus.TRIALING);
                subscription.setGraceUntil(null);
            }
            case "active" -> {
                subscription.setStatus(SubscriptionStatus.ACTIVE);
                subscription.setGraceUntil(null);
            }
            case "incomplete" -> {
                subscription.setStatus(SubscriptionStatus.PENDING);
                subscription.setGraceUntil(null);
            }
            case "past_due" -> applyPastDue(subscription, now);
            default -> {
                subscription.setStatus(SubscriptionStatus.CANCELED);
                if ("canceled".equals(normalized)
                        || "unpaid".equals(normalized)
                        || "incomplete_expired".equals(normalized)
                        || "paused".equals(normalized)) {
                    subscription.setGraceUntil(null);
                }
            }
        }
    }

    private void applyPastDue(Subscription subscription, Instant now) {
        Instant existingGrace = subscription.getGraceUntil();
        if (existingGrace != null) {
            // Não estende carência já concedida; após expirar, permanece cancelada.
            subscription.setStatus(existingGrace.isAfter(now)
                    ? SubscriptionStatus.GRACE : SubscriptionStatus.CANCELED);
            return;
        }
        if (settings.graceDays() > 0) {
            Instant deadline = settings.graceDeadline(now);
            if (deadline.isAfter(now)) {
                subscription.setGraceUntil(deadline);
                subscription.setStatus(SubscriptionStatus.GRACE);
                return;
            }
        }
        subscription.setStatus(SubscriptionStatus.CANCELED);
    }

    private String resolveOrCreateCustomer(UUID userId) {
        Optional<StripeCustomer> mapping = stripeCustomerRepository.findByUserId(userId);
        if (mapping.isPresent() && hasText(mapping.get().getStripeCustomerId())) {
            return mapping.get().getStripeCustomerId();
        }
        UserProfile profile = profilesBestEffort(List.of(userId)).get(userId);
        Map<String, String> metadata = new LinkedHashMap<>();
        metadata.put("userId", userId.toString());
        CreatedCustomer created = stripeGateway.createCustomer(new CreateCustomerCommand(
                userId.toString(),
                profile == null ? null : profile.email(),
                profile == null ? null : profile.username(),
                metadata
        ));
        if (created == null || !hasText(created.stripeCustomerId())) {
            throw new PaymentExceptions.PaymentGatewayException(
                    "Resposta inválida do provedor de pagamento");
        }
        upsertCustomerMapping(userId, created.stripeCustomerId());
        return created.stripeCustomerId();
    }

    private void upsertCustomerMapping(UUID userId, String stripeCustomerId) {
        if (userId == null || !hasText(stripeCustomerId)) {
            return;
        }
        Optional<StripeCustomer> byUser = stripeCustomerRepository.findByUserId(userId);
        if (byUser.isPresent()) {
            StripeCustomer mapping = byUser.get();
            if (!stripeCustomerId.equals(mapping.getStripeCustomerId())) {
                Optional<StripeCustomer> claimed =
                        stripeCustomerRepository.findByStripeCustomerId(stripeCustomerId);
                if (claimed.isEmpty()) {
                    mapping.setStripeCustomerId(stripeCustomerId);
                    stripeCustomerRepository.save(mapping);
                }
            }
            return;
        }
        if (stripeCustomerRepository.findByStripeCustomerId(stripeCustomerId).isPresent()) {
            return;
        }
        StripeCustomer mapping = new StripeCustomer();
        mapping.setUserId(userId);
        mapping.setStripeCustomerId(stripeCustomerId);
        stripeCustomerRepository.save(mapping);
    }

    private Subscription findOrThrow(UUID subscriptionId) {
        if (subscriptionId == null) {
            throw new PaymentExceptions.BadRequestException("id da assinatura é obrigatório");
        }
        return subscriptionRepository.findById(subscriptionId)
                .orElseThrow(() -> new PaymentExceptions.NotFoundException("Assinatura não encontrada"));
    }

    private AdminSubscriptionResponse adminResponseFor(Subscription subscription, Instant now) {
        Map<String, String> planNames = planNames();
        UserProfile profile = null;
        if (subscription.getUserId() != null) {
            profile = profilesBestEffort(List.of(subscription.getUserId())).get(subscription.getUserId());
        }
        return toAdminResponse(subscription, profile, planNames, now);
    }

    private AdminSubscriptionResponse toAdminResponse(
            Subscription subscription,
            UserProfile profile,
            Map<String, String> planNames,
            Instant now
    ) {
        return new AdminSubscriptionResponse(
                subscription.getId(),
                subscription.getUserId(),
                profile == null ? null : profile.username(),
                profile == null ? null : profile.email(),
                subscription.getPlanCode(),
                planNames.getOrDefault(subscription.getPlanCode(), subscription.getPlanCode()),
                subscription.getCycle() == null ? null : subscription.getCycle().name(),
                EntitlementService.effectiveStatus(subscription, now).name(),
                subscription.getStripeStatus(),
                subscription.getStripeCustomerId(),
                subscription.getStripeSubscriptionId(),
                subscription.getCurrentPeriodStart(),
                subscription.getCurrentPeriodEnd(),
                subscription.getGraceUntil(),
                subscription.isCancelAtPeriodEnd(),
                subscription.getTrialEnd(),
                subscription.getCreatedDate(),
                subscription.getUpdatedDate()
        );
    }

    private SubscriptionSummaryResponse toSummary(Subscription subscription, Instant now) {
        String planName = planRepository.findById(subscription.getPlanCode())
                .map(Plan::getName)
                .orElse(subscription.getPlanCode());
        return new SubscriptionSummaryResponse(
                subscription.getPlanCode(),
                planName,
                subscription.getCycle() == null ? null : subscription.getCycle().name(),
                EntitlementService.effectiveStatus(subscription, now).name(),
                subscription.getCurrentPeriodStart(),
                subscription.getCurrentPeriodEnd(),
                subscription.getGraceUntil(),
                subscription.isCancelAtPeriodEnd(),
                subscription.getTrialEnd()
        );
    }

    private Map<String, String> planNames() {
        Map<String, String> names = new HashMap<>();
        List<Plan> plans = planRepository.findAll();
        if (plans != null) {
            for (Plan plan : plans) {
                if (plan.getCode() != null) {
                    names.put(plan.getCode().toUpperCase(Locale.ROOT), plan.getName());
                }
            }
        }
        return names;
    }

    private Map<UUID, UserProfile> profilesBestEffort(Collection<UUID> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Collections.emptyMap();
        }
        try {
            Map<UUID, UserProfile> profiles = usersClient.findProfiles(userIds);
            return profiles == null ? Collections.emptyMap() : profiles;
        } catch (RuntimeException ignored) {
            return Collections.emptyMap();
        }
    }

    private ValidatedCheckout validateCheckout(CheckoutRequest request) {
        if (request == null) {
            throw new PaymentExceptions.BadRequestException("Requisição inválida");
        }
        PlanCode planCode = PlanCode.parse(request.planCode());
        if (planCode == null) {
            throw new PaymentExceptions.BadRequestException("planCode inválido");
        }
        SubscriptionCycle cycle = SubscriptionCycle.parse(request.cycle());
        if (cycle == null) {
            throw new PaymentExceptions.BadRequestException("cycle inválido");
        }
        return new ValidatedCheckout(planCode, cycle);
    }

    private Map<String, PlanPriceResponse> pricesOf(Plan plan) {
        Map<String, PlanPriceResponse> prices = new LinkedHashMap<>();
        prices.put(SubscriptionCycle.MONTHLY.name(),
                new PlanPriceResponse(plan.getPriceMonthlyCents(), CURRENCY_BRL));
        prices.put(SubscriptionCycle.QUARTERLY.name(),
                new PlanPriceResponse(plan.getPriceQuarterlyCents(), CURRENCY_BRL));
        prices.put(SubscriptionCycle.YEARLY.name(),
                new PlanPriceResponse(plan.getPriceYearlyCents(), CURRENCY_BRL));
        return Collections.unmodifiableMap(prices);
    }

    private List<String> parseEntitledApps(String entitledApps) {
        if (entitledApps == null || entitledApps.isBlank()) {
            return List.of();
        }
        Map<String, String> unique = new LinkedHashMap<>();
        for (String token : entitledApps.split(",")) {
            String trimmed = token.trim().toUpperCase(Locale.ROOT);
            if (!trimmed.isEmpty()) {
                unique.put(trimmed, trimmed);
            }
        }
        return List.copyOf(unique.values());
    }

    private static String metadataValue(StripeSubscriptionState state, String key) {
        if (state == null || state.metadata() == null) {
            return null;
        }
        return state.metadata().get(key);
    }

    private static String firstNonBlank(String first, String second) {
        if (hasText(first)) {
            return first.trim();
        }
        if (hasText(second)) {
            return second.trim();
        }
        return null;
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static UUID parseUuid(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(value.trim());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private record ValidatedCheckout(PlanCode planCode, SubscriptionCycle cycle) {
    }
}
