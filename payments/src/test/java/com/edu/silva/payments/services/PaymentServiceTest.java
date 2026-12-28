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
import com.edu.silva.payments.gateway.StripePaymentGateway.CreatePaymentLinkCommand;
import com.edu.silva.payments.gateway.StripePaymentGateway.CreatedPaymentLink;
import com.edu.silva.payments.gateway.StripePaymentGateway.StripeWebhookEvent;
import com.edu.silva.payments.infra.connect.ConnectSettings;
import com.edu.silva.payments.repositories.PaymentLinkRepository;
import com.edu.silva.payments.repositories.PaymentWebhookEventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    @Mock
    private PaymentLinkRepository paymentLinkRepository;
    @Mock
    private PaymentWebhookEventRepository webhookEventRepository;
    @Mock
    private StripePaymentGateway stripeGateway;
    @Mock
    private BudgetsClient budgetsClient;
    @Mock
    private SubscriptionService subscriptionService;
    @Mock
    private ConnectService connectService;
    @Mock
    private StudyCreditService studyCreditService;

    private PaymentService service;
    private UUID budgetId;
    private UUID userId;

    @BeforeEach
    void setUp() {
        ConnectSettings settings = new ConnectSettings(
                "BR", "http://localhost", null, null, BigDecimal.ZERO, 0L);
        service = new PaymentService(
                paymentLinkRepository, webhookEventRepository, stripeGateway, budgetsClient,
                subscriptionService, connectService, new PaymentFeeCalculator(settings),
                studyCreditService);
        budgetId = UUID.randomUUID();
        userId = UUID.randomUUID();
        lenient().when(connectService.requireReadyStripeAccountId(userId)).thenReturn("acct_test");
    }

    private CreatePaymentLinkRequest validRequest() {
        return new CreatePaymentLinkRequest(
                budgetId,
                userId,
                UUID.randomUUID(),
                "Cliente",
                "cliente@example.com",
                12345L,
                "BRL",
                "Orçamento",
                "https://app.example.com/app/budgets/approval/token"
        );
    }

    private PaymentLink existingLink(PaymentLinkStatus status) {
        PaymentLink link = new PaymentLink();
        link.setId(UUID.randomUUID());
        link.setBudgetId(budgetId);
        link.setUserId(userId);
        link.setStripePaymentLinkId("plink_existing");
        link.setUrl("https://checkout.stripe.com/c/pay/plink_existing");
        link.setAmountCents(12345L);
        link.setBaseAmountCents(12345L);
        link.setFeeAmountCents(0L);
        link.setCurrency("BRL");
        link.setStatus(status);
        link.setCreatedDate(Instant.now());
        return link;
    }

    private void stubSaveReturnsArgument() {
        when(paymentLinkRepository.saveAndFlush(any(PaymentLink.class))).thenAnswer(invocation -> {
            PaymentLink link = invocation.getArgument(0);
            if (link.getId() == null) {
                link.setId(UUID.randomUUID());
            }
            if (link.getCreatedDate() == null) {
                link.setCreatedDate(Instant.now());
            }
            return link;
        });
    }

    @Test
    void shouldCreatePaymentLinkAndPersistActiveLink() {
        when(paymentLinkRepository.findFirstByBudgetIdAndUserIdAndStatusOrderByCreatedDateDesc(
                budgetId, userId, PaymentLinkStatus.PAID)).thenReturn(Optional.empty());
        when(paymentLinkRepository.findFirstByBudgetIdAndUserIdAndStatusOrderByCreatedDateDesc(
                budgetId, userId, PaymentLinkStatus.ACTIVE)).thenReturn(Optional.empty());
        when(paymentLinkRepository.findByBudgetIdAndUserIdAndStatusIn(eq(budgetId), eq(userId), any()))
                .thenReturn(List.of());
        when(stripeGateway.createPaymentLink(any()))
                .thenReturn(new CreatedPaymentLink("plink_new", "https://checkout.stripe.com/c/pay/plink_new"));
        stubSaveReturnsArgument();

        PaymentLinkResponse response = service.createPaymentLink(validRequest());

        ArgumentCaptor<CreatePaymentLinkCommand> commandCaptor =
                ArgumentCaptor.forClass(CreatePaymentLinkCommand.class);
        verify(stripeGateway).createPaymentLink(commandCaptor.capture());
        CreatePaymentLinkCommand command = commandCaptor.getValue();
        assertThat(command.amountCents()).isEqualTo(12345L);
        assertThat(command.baseAmountCents()).isEqualTo(12345L);
        assertThat(command.feeAmountCents()).isZero();
        assertThat(command.stripeAccountId()).isEqualTo("acct_test");
        assertThat(command.metadataBudgetId()).isEqualTo(budgetId.toString());
        assertThat(command.metadataUserId()).isEqualTo(userId.toString());
        assertThat(command.currency()).isEqualTo("BRL");
        assertThat(command.productName()).isEqualTo("Orçamento");
        assertThat(command.productDescription()).isEqualTo("Pagamento de orçamento");
        assertThat(command.returnUrl()).isEqualTo("https://app.example.com/app/budgets/approval/token");

        ArgumentCaptor<PaymentLink> linkCaptor = ArgumentCaptor.forClass(PaymentLink.class);
        verify(paymentLinkRepository).saveAndFlush(linkCaptor.capture());
        PaymentLink saved = linkCaptor.getValue();
        assertThat(saved.getBudgetId()).isEqualTo(budgetId);
        assertThat(saved.getUserId()).isEqualTo(userId);
        assertThat(saved.getStatus()).isEqualTo(PaymentLinkStatus.ACTIVE);
        assertThat(saved.getCurrency()).isEqualTo("BRL");
        assertThat(saved.getStripePaymentLinkId()).isEqualTo("plink_new");
        assertThat(saved.getUrl()).isEqualTo("https://checkout.stripe.com/c/pay/plink_new");
        assertThat(saved.getAmountCents()).isEqualTo(12345L);
        assertThat(saved.getBaseAmountCents()).isEqualTo(12345L);
        assertThat(saved.getFeeAmountCents()).isZero();
        assertThat(saved.getStripeAccountId()).isEqualTo("acct_test");

        assertThat(response.stripePaymentLinkId()).isEqualTo("plink_new");
        assertThat(response.url()).isEqualTo("https://checkout.stripe.com/c/pay/plink_new");
        assertThat(response.amountCents()).isEqualTo(12345L);
        assertThat(response.baseAmountCents()).isEqualTo(12345L);
        assertThat(response.feeAmountCents()).isZero();
        assertThat(response.status()).isEqualTo("ACTIVE");
        assertThat(response.createdAt()).isNotNull();
    }

    @Test
    void shouldEmbedCardFeeAndDeactivatePreviousLinkOnItsConnectedAccount() {
        ConnectSettings feeSettings = new ConnectSettings(
                "BR", "http://localhost", null, null, new BigDecimal("3.99"), 39L);
        PaymentService feeService = new PaymentService(
                paymentLinkRepository, webhookEventRepository, stripeGateway, budgetsClient,
                subscriptionService, connectService, new PaymentFeeCalculator(feeSettings),
                studyCreditService);
        when(paymentLinkRepository.findFirstByBudgetIdAndUserIdAndStatusOrderByCreatedDateDesc(
                budgetId, userId, PaymentLinkStatus.PAID)).thenReturn(Optional.empty());
        when(paymentLinkRepository.findFirstByBudgetIdAndUserIdAndStatusOrderByCreatedDateDesc(
                budgetId, userId, PaymentLinkStatus.ACTIVE)).thenReturn(Optional.empty());
        PaymentLink previous = existingLink(PaymentLinkStatus.CANCELED);
        previous.setStripeAccountId("acct_other");
        when(paymentLinkRepository.findByBudgetIdAndUserIdAndStatusIn(eq(budgetId), eq(userId), any()))
                .thenReturn(List.of(previous));
        when(stripeGateway.createPaymentLink(any()))
                .thenReturn(new CreatedPaymentLink("plink_fee", "https://pay.example.com/plink_fee"));
        stubSaveReturnsArgument();

        PaymentLinkResponse response = feeService.createPaymentLink(validRequest());

        verify(stripeGateway).deactivatePaymentLink("plink_existing");
        ArgumentCaptor<CreatePaymentLinkCommand> commandCaptor =
                ArgumentCaptor.forClass(CreatePaymentLinkCommand.class);
        verify(stripeGateway).createPaymentLink(commandCaptor.capture());
        CreatePaymentLinkCommand command = commandCaptor.getValue();
        assertThat(command.baseAmountCents()).isEqualTo(12345L);
        assertThat(command.feeAmountCents()).isEqualTo(554L);
        assertThat(command.amountCents()).isEqualTo(12899L);
        assertThat(command.stripeAccountId()).isEqualTo("acct_test");

        ArgumentCaptor<PaymentLink> linkCaptor = ArgumentCaptor.forClass(PaymentLink.class);
        verify(paymentLinkRepository).saveAndFlush(linkCaptor.capture());
        PaymentLink saved = linkCaptor.getValue();
        assertThat(saved.getBaseAmountCents()).isEqualTo(12345L);
        assertThat(saved.getFeeAmountCents()).isEqualTo(554L);
        assertThat(saved.getAmountCents()).isEqualTo(12899L);
        assertThat(saved.getStripeAccountId()).isEqualTo("acct_test");
        assertThat(response.baseAmountCents()).isEqualTo(12345L);
        assertThat(response.feeAmountCents()).isEqualTo(554L);
        assertThat(response.amountCents()).isEqualTo(12899L);
    }

    @Test
    void shouldPropagateConnectConflictWithoutCallingStripeOrSaving() {
        when(paymentLinkRepository.findFirstByBudgetIdAndUserIdAndStatusOrderByCreatedDateDesc(
                budgetId, userId, PaymentLinkStatus.PAID)).thenReturn(Optional.empty());
        when(paymentLinkRepository.findFirstByBudgetIdAndUserIdAndStatusOrderByCreatedDateDesc(
                budgetId, userId, PaymentLinkStatus.ACTIVE)).thenReturn(Optional.empty());
        when(connectService.requireReadyStripeAccountId(userId))
                .thenThrow(new PaymentExceptions.ConflictException("Conclua o cadastro de recebimentos"));

        assertThatThrownBy(() -> service.createPaymentLink(validRequest()))
                .isInstanceOf(PaymentExceptions.ConflictException.class)
                .hasMessageContaining("Conclua o cadastro de recebimentos");

        verifyNoInteractions(stripeGateway, budgetsClient);
        verify(paymentLinkRepository, never()).saveAndFlush(any());
    }

    @Test
    void shouldNormalizeCurrencyDescriptionAndTrimStrings() {
        when(paymentLinkRepository.findFirstByBudgetIdAndUserIdAndStatusOrderByCreatedDateDesc(
                budgetId, userId, PaymentLinkStatus.PAID)).thenReturn(Optional.empty());
        when(paymentLinkRepository.findFirstByBudgetIdAndUserIdAndStatusOrderByCreatedDateDesc(
                budgetId, userId, PaymentLinkStatus.ACTIVE)).thenReturn(Optional.empty());
        when(paymentLinkRepository.findByBudgetIdAndUserIdAndStatusIn(eq(budgetId), eq(userId), any()))
                .thenReturn(List.of());
        when(stripeGateway.createPaymentLink(any()))
                .thenReturn(new CreatedPaymentLink("plink_new", "https://pay.example.com/plink_new"));
        stubSaveReturnsArgument();

        CreatePaymentLinkRequest request = new CreatePaymentLinkRequest(
                budgetId, userId, null, "  Cliente  ", "  cliente@example.com  ", 999L, "brl",
                "   ", "  https://app.example.com/return  ");

        service.createPaymentLink(request);

        ArgumentCaptor<CreatePaymentLinkCommand> commandCaptor =
                ArgumentCaptor.forClass(CreatePaymentLinkCommand.class);
        verify(stripeGateway).createPaymentLink(commandCaptor.capture());
        assertThat(commandCaptor.getValue().currency()).isEqualTo("BRL");
        assertThat(commandCaptor.getValue().productName()).isEqualTo("Orçamento");
        assertThat(commandCaptor.getValue().returnUrl()).isEqualTo("https://app.example.com/return");

        ArgumentCaptor<PaymentLink> linkCaptor = ArgumentCaptor.forClass(PaymentLink.class);
        verify(paymentLinkRepository).saveAndFlush(linkCaptor.capture());
        assertThat(linkCaptor.getValue().getClientName()).isEqualTo("Cliente");
        assertThat(linkCaptor.getValue().getClientEmail()).isEqualTo("cliente@example.com");
    }

    @Test
    void shouldReturnExistingActiveLinkIdempotently() {
        PaymentLink active = existingLink(PaymentLinkStatus.ACTIVE);
        when(paymentLinkRepository.findFirstByBudgetIdAndUserIdAndStatusOrderByCreatedDateDesc(
                budgetId, userId, PaymentLinkStatus.PAID)).thenReturn(Optional.empty());
        when(paymentLinkRepository.findFirstByBudgetIdAndUserIdAndStatusOrderByCreatedDateDesc(
                budgetId, userId, PaymentLinkStatus.ACTIVE)).thenReturn(Optional.of(active));

        PaymentLinkResponse response = service.createPaymentLink(validRequest());

        assertThat(response.id()).isEqualTo(active.getId());
        assertThat(response.stripePaymentLinkId()).isEqualTo("plink_existing");
        assertThat(response.url()).isEqualTo(active.getUrl());
        verifyNoInteractions(stripeGateway, budgetsClient);
        verify(paymentLinkRepository, never()).saveAndFlush(any());
    }

    @Test
    void shouldRejectCreationWhenBudgetAlreadyPaid() {
        when(paymentLinkRepository.findFirstByBudgetIdAndUserIdAndStatusOrderByCreatedDateDesc(
                budgetId, userId, PaymentLinkStatus.PAID))
                .thenReturn(Optional.of(existingLink(PaymentLinkStatus.PAID)));

        assertThatThrownBy(() -> service.createPaymentLink(validRequest()))
                .isInstanceOf(PaymentExceptions.ConflictException.class);

        verifyNoInteractions(stripeGateway, budgetsClient);
    }

    @Test
    void shouldDeactivatePreviousCanceledAndExpiredLinksBestEffortBeforeCreatingNew() {
        when(paymentLinkRepository.findFirstByBudgetIdAndUserIdAndStatusOrderByCreatedDateDesc(
                budgetId, userId, PaymentLinkStatus.PAID)).thenReturn(Optional.empty());
        when(paymentLinkRepository.findFirstByBudgetIdAndUserIdAndStatusOrderByCreatedDateDesc(
                budgetId, userId, PaymentLinkStatus.ACTIVE)).thenReturn(Optional.empty());
        PaymentLink canceled = existingLink(PaymentLinkStatus.CANCELED);
        PaymentLink expired = existingLink(PaymentLinkStatus.EXPIRED);
        expired.setStripePaymentLinkId("plink_expired");
        when(paymentLinkRepository.findByBudgetIdAndUserIdAndStatusIn(eq(budgetId), eq(userId), any()))
                .thenReturn(List.of(canceled, expired));
        doThrow(new PaymentExceptions.PaymentGatewayException("já inativo"))
                .when(stripeGateway).deactivatePaymentLink("plink_existing");
        when(stripeGateway.createPaymentLink(any()))
                .thenReturn(new CreatedPaymentLink("plink_new", "https://pay.example.com/plink_new"));
        stubSaveReturnsArgument();

        PaymentLinkResponse response = service.createPaymentLink(validRequest());

        verify(stripeGateway).deactivatePaymentLink("plink_existing");
        verify(stripeGateway).deactivatePaymentLink("plink_expired");
        assertThat(response.stripePaymentLinkId()).isEqualTo("plink_new");
    }

    @Test
    void shouldPropagateGatewayNotConfiguredWithoutPersisting() {
        when(paymentLinkRepository.findFirstByBudgetIdAndUserIdAndStatusOrderByCreatedDateDesc(
                budgetId, userId, PaymentLinkStatus.PAID)).thenReturn(Optional.empty());
        when(paymentLinkRepository.findFirstByBudgetIdAndUserIdAndStatusOrderByCreatedDateDesc(
                budgetId, userId, PaymentLinkStatus.ACTIVE)).thenReturn(Optional.empty());
        when(paymentLinkRepository.findByBudgetIdAndUserIdAndStatusIn(eq(budgetId), eq(userId), any()))
                .thenReturn(List.of());
        when(stripeGateway.createPaymentLink(any()))
                .thenThrow(new PaymentExceptions.PaymentGatewayNotConfiguredException("Stripe não configurado"));

        assertThatThrownBy(() -> service.createPaymentLink(validRequest()))
                .isInstanceOf(PaymentExceptions.PaymentGatewayNotConfiguredException.class);

        verify(paymentLinkRepository, never()).saveAndFlush(any());
    }

    @Test
    void shouldRejectMissingRequiredFields() {
        assertThatThrownBy(() -> service.createPaymentLink(null))
                .isInstanceOf(PaymentExceptions.BadRequestException.class);
        assertThatThrownBy(() -> service.createPaymentLink(new CreatePaymentLinkRequest(
                null, userId, null, null, null, 100L, "BRL", null, null)))
                .isInstanceOf(PaymentExceptions.BadRequestException.class);
        assertThatThrownBy(() -> service.createPaymentLink(new CreatePaymentLinkRequest(
                budgetId, null, null, null, null, 100L, "BRL", null, null)))
                .isInstanceOf(PaymentExceptions.BadRequestException.class);
    }

    @Test
    void shouldRejectNonPositiveAmountAndUnsupportedCurrency() {
        assertThatThrownBy(() -> service.createPaymentLink(new CreatePaymentLinkRequest(
                budgetId, userId, null, null, null, null, "BRL", null, null)))
                .isInstanceOf(PaymentExceptions.BadRequestException.class);
        assertThatThrownBy(() -> service.createPaymentLink(new CreatePaymentLinkRequest(
                budgetId, userId, null, null, null, 0L, "BRL", null, null)))
                .isInstanceOf(PaymentExceptions.BadRequestException.class);
        assertThatThrownBy(() -> service.createPaymentLink(new CreatePaymentLinkRequest(
                budgetId, userId, null, null, null, -10L, "BRL", null, null)))
                .isInstanceOf(PaymentExceptions.BadRequestException.class);
        assertThatThrownBy(() -> service.createPaymentLink(new CreatePaymentLinkRequest(
                budgetId, userId, null, null, null, 100L, " ", null, null)))
                .isInstanceOf(PaymentExceptions.BadRequestException.class);
        assertThatThrownBy(() -> service.createPaymentLink(new CreatePaymentLinkRequest(
                budgetId, userId, null, null, null, 100L, "USD", null, null)))
                .isInstanceOf(PaymentExceptions.BadRequestException.class);
    }

    @Test
    void shouldRejectInvalidLengthsAndReturnUrl() {
        assertThatThrownBy(() -> service.createPaymentLink(new CreatePaymentLinkRequest(
                budgetId, userId, null, "x".repeat(256), null, 100L, "BRL", null, null)))
                .isInstanceOf(PaymentExceptions.BadRequestException.class);
        assertThatThrownBy(() -> service.createPaymentLink(new CreatePaymentLinkRequest(
                budgetId, userId, null, null, "x".repeat(256), 100L, "BRL", null, null)))
                .isInstanceOf(PaymentExceptions.BadRequestException.class);
        assertThatThrownBy(() -> service.createPaymentLink(new CreatePaymentLinkRequest(
                budgetId, userId, null, null, null, 100L, "BRL", "x".repeat(251), null)))
                .isInstanceOf(PaymentExceptions.BadRequestException.class);
        assertThatThrownBy(() -> service.createPaymentLink(new CreatePaymentLinkRequest(
                budgetId, userId, null, null, null, 100L, "BRL", null, "ftp://example.com")))
                .isInstanceOf(PaymentExceptions.BadRequestException.class);
        assertThatThrownBy(() -> service.createPaymentLink(new CreatePaymentLinkRequest(
                budgetId, userId, null, null, null, 100L, "BRL", null, "not a url")))
                .isInstanceOf(PaymentExceptions.BadRequestException.class);
    }

    @Test
    void shouldReturnLatestLinkStatus() {
        PaymentLink link = existingLink(PaymentLinkStatus.PAID);
        when(paymentLinkRepository.findFirstByBudgetIdAndUserIdOrderByCreatedDateDesc(budgetId, userId))
                .thenReturn(Optional.of(link));

        PaymentLinkResponse response = service.getCurrentPaymentLink(budgetId, userId);

        assertThat(response.stripePaymentLinkId()).isEqualTo("plink_existing");
        assertThat(response.status()).isEqualTo("PAID");
    }

    @Test
    void shouldReturnNotFoundWhenBudgetHasNoLink() {
        when(paymentLinkRepository.findFirstByBudgetIdAndUserIdOrderByCreatedDateDesc(budgetId, userId))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getCurrentPaymentLink(budgetId, userId))
                .isInstanceOf(PaymentExceptions.NotFoundException.class);
    }

    @Test
    void shouldRejectGetWithoutIds() {
        assertThatThrownBy(() -> service.getCurrentPaymentLink(null, userId))
                .isInstanceOf(PaymentExceptions.BadRequestException.class);
        assertThatThrownBy(() -> service.getCurrentPaymentLink(budgetId, null))
                .isInstanceOf(PaymentExceptions.BadRequestException.class);
    }

    private StripeWebhookEvent paidEvent(String eventType, String paymentLinkId, Long amount, String currency) {
        return new StripeWebhookEvent(
                "evt_1", eventType, paymentLinkId, "paid", amount, currency, "complete");
    }

    private void stubEvent(StripeWebhookEvent event) {
        when(stripeGateway.verifyAndParseWebhook("payload", "sig")).thenReturn(event);
    }

    private void stubEventSave() {
        when(webhookEventRepository.saveAndFlush(any(PaymentWebhookEvent.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void shouldIgnoreDuplicateWebhookEvent() {
        stubEvent(paidEvent("checkout.session.completed", "plink_existing", 12345L, "brl"));
        when(webhookEventRepository.existsById("evt_1")).thenReturn(true);

        service.handleWebhook("payload", "sig");

        verifyNoInteractions(paymentLinkRepository, budgetsClient);
        verify(webhookEventRepository, never()).saveAndFlush(any());
    }

    @Test
    void shouldRecordAndIgnoreUnhandledEventType() {
        stubEvent(new StripeWebhookEvent("evt_1", "payment_intent.created",
                null, null, null, null, null));
        when(webhookEventRepository.existsById("evt_1")).thenReturn(false);
        stubEventSave();

        service.handleWebhook("payload", "sig");

        ArgumentCaptor<PaymentWebhookEvent> captor = ArgumentCaptor.forClass(PaymentWebhookEvent.class);
        verify(webhookEventRepository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getEventId()).isEqualTo("evt_1");
        verifyNoInteractions(paymentLinkRepository, budgetsClient);
    }

    @Test
    void shouldRecordAndIgnoreCompletedCheckoutWhenNotPaid() {
        StripeWebhookEvent event = new StripeWebhookEvent(
                "evt_1", "checkout.session.completed", "plink_existing", "unpaid",
                12345L, "brl", "complete");
        stubEvent(event);
        when(webhookEventRepository.existsById("evt_1")).thenReturn(false);
        stubEventSave();

        service.handleWebhook("payload", "sig");

        verify(webhookEventRepository).saveAndFlush(any(PaymentWebhookEvent.class));
        verifyNoInteractions(paymentLinkRepository, budgetsClient);
    }

    @Test
    void shouldRecordAndIgnoreEventWithoutPaymentLink() {
        stubEvent(paidEvent("checkout.session.completed", null, 12345L, "brl"));
        when(webhookEventRepository.existsById("evt_1")).thenReturn(false);
        stubEventSave();

        service.handleWebhook("payload", "sig");

        verify(webhookEventRepository).saveAndFlush(any(PaymentWebhookEvent.class));
        verifyNoInteractions(paymentLinkRepository, budgetsClient);
    }

    @Test
    void shouldRecordAndIgnoreUnknownPaymentLink() {
        stubEvent(paidEvent("checkout.session.completed", "plink_unknown", 12345L, "brl"));
        when(webhookEventRepository.existsById("evt_1")).thenReturn(false);
        when(paymentLinkRepository.findByStripePaymentLinkId("plink_unknown"))
                .thenReturn(Optional.empty());
        stubEventSave();

        service.handleWebhook("payload", "sig");

        verify(webhookEventRepository).saveAndFlush(any(PaymentWebhookEvent.class));
        verify(paymentLinkRepository, never()).saveAndFlush(any());
        verifyNoInteractions(budgetsClient);
    }

    @Test
    void shouldIgnoreEventWithMismatchedAmount() {
        PaymentLink link = existingLink(PaymentLinkStatus.ACTIVE);
        stubEvent(paidEvent("checkout.session.completed", "plink_existing", 999L, "brl"));
        when(webhookEventRepository.existsById("evt_1")).thenReturn(false);
        when(paymentLinkRepository.findByStripePaymentLinkId("plink_existing"))
                .thenReturn(Optional.of(link));
        stubEventSave();

        service.handleWebhook("payload", "sig");

        assertThat(link.getStatus()).isEqualTo(PaymentLinkStatus.ACTIVE);
        verify(paymentLinkRepository, never()).saveAndFlush(any());
        verify(webhookEventRepository).saveAndFlush(any(PaymentWebhookEvent.class));
        verifyNoInteractions(budgetsClient);
    }

    @Test
    void shouldIgnoreEventWithMismatchedCurrency() {
        PaymentLink link = existingLink(PaymentLinkStatus.ACTIVE);
        stubEvent(paidEvent("checkout.session.completed", "plink_existing", 12345L, "usd"));
        when(webhookEventRepository.existsById("evt_1")).thenReturn(false);
        when(paymentLinkRepository.findByStripePaymentLinkId("plink_existing"))
                .thenReturn(Optional.of(link));
        stubEventSave();

        service.handleWebhook("payload", "sig");

        assertThat(link.getStatus()).isEqualTo(PaymentLinkStatus.ACTIVE);
        verify(paymentLinkRepository, never()).saveAndFlush(any());
        verifyNoInteractions(budgetsClient);
    }

    @Test
    void shouldMarkPaidAndNotifyBudgetsOnPaidCheckoutCompleted() {
        PaymentLink link = existingLink(PaymentLinkStatus.ACTIVE);
        stubEvent(paidEvent("checkout.session.completed", "plink_existing", 12345L, "brl"));
        when(webhookEventRepository.existsById("evt_1")).thenReturn(false);
        when(paymentLinkRepository.findByStripePaymentLinkId("plink_existing"))
                .thenReturn(Optional.of(link));
        when(paymentLinkRepository.saveAndFlush(link)).thenReturn(link);
        stubEventSave();

        service.handleWebhook("payload", "sig");

        assertThat(link.getStatus()).isEqualTo(PaymentLinkStatus.PAID);
        assertThat(link.getPaidAt()).isNotNull();
        ArgumentCaptor<BudgetPaymentCallbackRequest> callbackCaptor =
                ArgumentCaptor.forClass(BudgetPaymentCallbackRequest.class);
        verify(budgetsClient).notifyPaymentStatus(callbackCaptor.capture());
        BudgetPaymentCallbackRequest callback = callbackCaptor.getValue();
        assertThat(callback.budgetId()).isEqualTo(budgetId);
        assertThat(callback.paymentLinkId()).isEqualTo("plink_existing");
        assertThat(callback.paymentStatus()).isEqualTo("PAID");
        assertThat(callback.paidAt()).isEqualTo(link.getPaidAt().toString());
        verify(stripeGateway).deactivatePaymentLink("plink_existing");

        ArgumentCaptor<PaymentWebhookEvent> eventCaptor = ArgumentCaptor.forClass(PaymentWebhookEvent.class);
        verify(webhookEventRepository).saveAndFlush(eventCaptor.capture());
        assertThat(eventCaptor.getValue().getEventId()).isEqualTo("evt_1");
        assertThat(eventCaptor.getValue().getEventType()).isEqualTo("checkout.session.completed");
    }

    @Test
    void shouldMarkDestinationChargeLinkPaidOnPlatformWebhookWithoutConnectedAccount() {
        PaymentLink link = existingLink(PaymentLinkStatus.ACTIVE);
        link.setStripeAccountId("acct_destination");
        stubEvent(paidEvent("checkout.session.completed", "plink_existing", 12345L, "brl"));
        when(webhookEventRepository.existsById("evt_1")).thenReturn(false);
        when(paymentLinkRepository.findByStripePaymentLinkId("plink_existing"))
                .thenReturn(Optional.of(link));
        when(paymentLinkRepository.saveAndFlush(link)).thenReturn(link);
        stubEventSave();

        service.handleWebhook("payload", "sig");

        assertThat(link.getStatus()).isEqualTo(PaymentLinkStatus.PAID);
        assertThat(link.getPaidAt()).isNotNull();
        verify(budgetsClient).notifyPaymentStatus(any(BudgetPaymentCallbackRequest.class));
        verify(webhookEventRepository).saveAndFlush(any(PaymentWebhookEvent.class));
    }

    @Test
    void shouldMarkPaidOnAsyncPaymentSucceeded() {
        PaymentLink link = existingLink(PaymentLinkStatus.ACTIVE);
        StripeWebhookEvent event = new StripeWebhookEvent(
                "evt_1", "checkout.session.async_payment_succeeded", "plink_existing",
                "paid", 12345L, "brl", "complete");
        stubEvent(event);
        when(webhookEventRepository.existsById("evt_1")).thenReturn(false);
        when(paymentLinkRepository.findByStripePaymentLinkId("plink_existing"))
                .thenReturn(Optional.of(link));
        when(paymentLinkRepository.saveAndFlush(link)).thenReturn(link);
        stubEventSave();

        service.handleWebhook("payload", "sig");

        assertThat(link.getStatus()).isEqualTo(PaymentLinkStatus.PAID);
        verify(budgetsClient).notifyPaymentStatus(any());
        verify(webhookEventRepository).saveAndFlush(any(PaymentWebhookEvent.class));
    }

    @Test
    void shouldNotRecordEventOrFailLinkWhenBudgetsCallbackFails() {
        PaymentLink link = existingLink(PaymentLinkStatus.ACTIVE);
        stubEvent(paidEvent("checkout.session.completed", "plink_existing", 12345L, "brl"));
        when(webhookEventRepository.existsById("evt_1")).thenReturn(false);
        when(paymentLinkRepository.findByStripePaymentLinkId("plink_existing"))
                .thenReturn(Optional.of(link));
        when(paymentLinkRepository.saveAndFlush(link)).thenReturn(link);
        doThrow(new PaymentExceptions.BudgetCallbackException("HTTP 500"))
                .when(budgetsClient).notifyPaymentStatus(any());

        assertThatThrownBy(() -> service.handleWebhook("payload", "sig"))
                .isInstanceOf(PaymentExceptions.BudgetCallbackException.class);

        assertThat(link.getStatus()).isEqualTo(PaymentLinkStatus.PAID);
        verify(paymentLinkRepository).saveAndFlush(link);
        verify(webhookEventRepository, never()).saveAndFlush(any());
        verify(budgetsClient).notifyPaymentStatus(any());
    }

    @Test
    void shouldRetryCallbackIdempotentlyWithoutDowngradingOrRecreatingLink() {
        PaymentLink link = existingLink(PaymentLinkStatus.PAID);
        Instant paidAt = Instant.parse("2026-01-10T12:00:00Z");
        link.setPaidAt(paidAt);
        stubEvent(paidEvent("checkout.session.completed", "plink_existing", 12345L, "brl"));
        when(webhookEventRepository.existsById("evt_1")).thenReturn(false);
        when(paymentLinkRepository.findByStripePaymentLinkId("plink_existing"))
                .thenReturn(Optional.of(link));
        stubEventSave();

        service.handleWebhook("payload", "sig");

        verify(paymentLinkRepository, never()).saveAndFlush(any(PaymentLink.class));
        ArgumentCaptor<BudgetPaymentCallbackRequest> captor =
                ArgumentCaptor.forClass(BudgetPaymentCallbackRequest.class);
        verify(budgetsClient).notifyPaymentStatus(captor.capture());
        assertThat(captor.getValue().paidAt()).isEqualTo(paidAt.toString());
        verify(webhookEventRepository).saveAndFlush(any(PaymentWebhookEvent.class));
    }

    @Test
    void shouldRejectWebhookEventWithoutIdOrType() {
        stubEvent(new StripeWebhookEvent(" ", "checkout.session.completed",
                "plink_existing", "paid", 12345L, "brl", "complete"));

        assertThatThrownBy(() -> service.handleWebhook("payload", "sig"))
                .isInstanceOf(PaymentExceptions.InvalidWebhookPayloadException.class);

        verifyNoInteractions(paymentLinkRepository, webhookEventRepository, budgetsClient);
    }

    @Test
    void shouldPropagateInvalidSignatureAndNotTouchStorage() {
        when(stripeGateway.verifyAndParseWebhook("payload", "bad"))
                .thenThrow(new PaymentExceptions.InvalidWebhookSignatureException("Assinatura inválida"));

        assertThatThrownBy(() -> service.handleWebhook("payload", "bad"))
                .isInstanceOf(PaymentExceptions.InvalidWebhookSignatureException.class);

        verifyNoInteractions(paymentLinkRepository, webhookEventRepository, budgetsClient);
    }

    @Test
    void shouldMarkExpiredAndNotifyBudgetsOnCheckoutExpired() {
        PaymentLink link = existingLink(PaymentLinkStatus.ACTIVE);
        StripeWebhookEvent event = new StripeWebhookEvent(
                "evt_1", "checkout.session.expired", "plink_existing",
                "unpaid", 12345L, "brl", "expired");
        stubEvent(event);
        when(webhookEventRepository.existsById("evt_1")).thenReturn(false);
        when(paymentLinkRepository.findByStripePaymentLinkId("plink_existing"))
                .thenReturn(Optional.of(link));
        when(paymentLinkRepository.saveAndFlush(link)).thenReturn(link);
        stubEventSave();

        service.handleWebhook("payload", "sig");

        assertThat(link.getStatus()).isEqualTo(PaymentLinkStatus.EXPIRED);
        assertThat(link.getPaidAt()).isNull();
        ArgumentCaptor<BudgetPaymentCallbackRequest> callbackCaptor =
                ArgumentCaptor.forClass(BudgetPaymentCallbackRequest.class);
        verify(budgetsClient).notifyPaymentStatus(callbackCaptor.capture());
        BudgetPaymentCallbackRequest callback = callbackCaptor.getValue();
        assertThat(callback.budgetId()).isEqualTo(budgetId);
        assertThat(callback.paymentLinkId()).isEqualTo("plink_existing");
        assertThat(callback.paymentStatus()).isEqualTo("EXPIRED");
        assertThat(callback.paidAt()).isNull();
        verify(paymentLinkRepository).saveAndFlush(link);
        verify(stripeGateway).deactivatePaymentLink("plink_existing");
        verify(webhookEventRepository).saveAndFlush(any(PaymentWebhookEvent.class));
    }

    @Test
    void shouldMarkCanceledAndNotifyBudgetsOnAsyncPaymentFailed() {
        PaymentLink link = existingLink(PaymentLinkStatus.ACTIVE);
        StripeWebhookEvent event = new StripeWebhookEvent(
                "evt_1", "checkout.session.async_payment_failed", "plink_existing",
                "unpaid", 12345L, "brl", "complete");
        stubEvent(event);
        when(webhookEventRepository.existsById("evt_1")).thenReturn(false);
        when(paymentLinkRepository.findByStripePaymentLinkId("plink_existing"))
                .thenReturn(Optional.of(link));
        when(paymentLinkRepository.saveAndFlush(link)).thenReturn(link);
        stubEventSave();

        service.handleWebhook("payload", "sig");

        assertThat(link.getStatus()).isEqualTo(PaymentLinkStatus.CANCELED);
        ArgumentCaptor<BudgetPaymentCallbackRequest> callbackCaptor =
                ArgumentCaptor.forClass(BudgetPaymentCallbackRequest.class);
        verify(budgetsClient).notifyPaymentStatus(callbackCaptor.capture());
        assertThat(callbackCaptor.getValue().paymentStatus()).isEqualTo("CANCELED");
        assertThat(callbackCaptor.getValue().paidAt()).isNull();
        verify(paymentLinkRepository).saveAndFlush(link);
        verify(stripeGateway).deactivatePaymentLink("plink_existing");
        verify(webhookEventRepository).saveAndFlush(any(PaymentWebhookEvent.class));
    }

    @Test
    void shouldIgnoreClosedEventsForNonActiveLink() {
        PaymentLink link = existingLink(PaymentLinkStatus.PAID);
        StripeWebhookEvent event = new StripeWebhookEvent(
                "evt_1", "checkout.session.expired", "plink_existing",
                "unpaid", 12345L, "brl", "expired");
        stubEvent(event);
        when(webhookEventRepository.existsById("evt_1")).thenReturn(false);
        when(paymentLinkRepository.findByStripePaymentLinkId("plink_existing"))
                .thenReturn(Optional.of(link));
        stubEventSave();

        service.handleWebhook("payload", "sig");

        assertThat(link.getStatus()).isEqualTo(PaymentLinkStatus.PAID);
        verify(paymentLinkRepository, never()).saveAndFlush(any(PaymentLink.class));
        verifyNoInteractions(budgetsClient);
        verify(stripeGateway, never()).deactivatePaymentLink(any());
        verify(webhookEventRepository).saveAndFlush(any(PaymentWebhookEvent.class));
    }

    @Test
    void shouldKeepLinkActiveAndNotRecordClosedEventWhenCallbackFails() {
        PaymentLink link = existingLink(PaymentLinkStatus.ACTIVE);
        StripeWebhookEvent event = new StripeWebhookEvent(
                "evt_1", "checkout.session.expired", "plink_existing",
                "unpaid", 12345L, "brl", "expired");
        stubEvent(event);
        when(webhookEventRepository.existsById("evt_1")).thenReturn(false);
        when(paymentLinkRepository.findByStripePaymentLinkId("plink_existing"))
                .thenReturn(Optional.of(link));
        doThrow(new PaymentExceptions.BudgetCallbackException("HTTP 500"))
                .when(budgetsClient).notifyPaymentStatus(any());

        assertThatThrownBy(() -> service.handleWebhook("payload", "sig"))
                .isInstanceOf(PaymentExceptions.BudgetCallbackException.class);

        assertThat(link.getStatus()).isEqualTo(PaymentLinkStatus.ACTIVE);
        verify(paymentLinkRepository, never()).saveAndFlush(any(PaymentLink.class));
        verify(stripeGateway, never()).deactivatePaymentLink(any());
        verify(webhookEventRepository, never()).saveAndFlush(any(PaymentWebhookEvent.class));
    }

    @Test
    void shouldRecordAndIgnoreClosedEventForUnknownLink() {
        StripeWebhookEvent event = new StripeWebhookEvent(
                "evt_1", "checkout.session.async_payment_failed", "plink_unknown",
                "unpaid", 12345L, "brl", "complete");
        stubEvent(event);
        when(webhookEventRepository.existsById("evt_1")).thenReturn(false);
        when(paymentLinkRepository.findByStripePaymentLinkId("plink_unknown"))
                .thenReturn(Optional.empty());
        stubEventSave();

        service.handleWebhook("payload", "sig");

        verify(webhookEventRepository).saveAndFlush(any(PaymentWebhookEvent.class));
        verifyNoInteractions(budgetsClient);
        verify(stripeGateway, never()).deactivatePaymentLink(any());
    }

    @Test
    void shouldExpireStaleActiveLinksNotifyingBudgetsAndDeactivating() {
        PaymentLink stale = existingLink(PaymentLinkStatus.ACTIVE);
        Instant cutoff = Instant.parse("2026-01-01T00:00:00Z");
        when(paymentLinkRepository.findByStatusAndCreatedDateBefore(
                PaymentLinkStatus.ACTIVE, cutoff)).thenReturn(List.of(stale));
        when(paymentLinkRepository.saveAndFlush(stale)).thenReturn(stale);

        int expired = service.expireActiveLinksBefore(cutoff);

        assertThat(expired).isEqualTo(1);
        assertThat(stale.getStatus()).isEqualTo(PaymentLinkStatus.EXPIRED);
        ArgumentCaptor<BudgetPaymentCallbackRequest> callbackCaptor =
                ArgumentCaptor.forClass(BudgetPaymentCallbackRequest.class);
        verify(budgetsClient).notifyPaymentStatus(callbackCaptor.capture());
        BudgetPaymentCallbackRequest callback = callbackCaptor.getValue();
        assertThat(callback.budgetId()).isEqualTo(budgetId);
        assertThat(callback.paymentLinkId()).isEqualTo("plink_existing");
        assertThat(callback.paymentStatus()).isEqualTo("EXPIRED");
        assertThat(callback.paidAt()).isNull();
        verify(paymentLinkRepository).saveAndFlush(stale);
        verify(stripeGateway).deactivatePaymentLink("plink_existing");
    }

    @Test
    void shouldKeepStaleLinkActiveWhenCallbackFailsAndContinueWithNext() {
        PaymentLink failing = existingLink(PaymentLinkStatus.ACTIVE);
        failing.setStripePaymentLinkId("plink_failing");
        PaymentLink next = existingLink(PaymentLinkStatus.ACTIVE);
        next.setStripePaymentLinkId("plink_next");
        Instant cutoff = Instant.parse("2026-01-01T00:00:00Z");
        when(paymentLinkRepository.findByStatusAndCreatedDateBefore(
                PaymentLinkStatus.ACTIVE, cutoff)).thenReturn(List.of(failing, next));
        doThrow(new PaymentExceptions.BudgetCallbackException("HTTP 500"))
                .when(budgetsClient).notifyPaymentStatus(
                        argThat(r -> "plink_failing".equals(r.paymentLinkId())));
        when(paymentLinkRepository.saveAndFlush(next)).thenReturn(next);

        int expired = service.expireActiveLinksBefore(cutoff);

        assertThat(expired).isEqualTo(1);
        assertThat(failing.getStatus()).isEqualTo(PaymentLinkStatus.ACTIVE);
        assertThat(next.getStatus()).isEqualTo(PaymentLinkStatus.EXPIRED);
        verify(paymentLinkRepository, never()).saveAndFlush(failing);
        verify(paymentLinkRepository).saveAndFlush(next);
        verify(stripeGateway, never()).deactivatePaymentLink("plink_failing");
        verify(stripeGateway).deactivatePaymentLink("plink_next");
    }

    @Test
    void shouldSkipStaleLinksThatAreNotActiveAnymore() {
        PaymentLink paid = existingLink(PaymentLinkStatus.PAID);
        Instant cutoff = Instant.parse("2026-01-01T00:00:00Z");
        when(paymentLinkRepository.findByStatusAndCreatedDateBefore(
                PaymentLinkStatus.ACTIVE, cutoff)).thenReturn(List.of(paid));

        int expired = service.expireActiveLinksBefore(cutoff);

        assertThat(expired).isZero();
        assertThat(paid.getStatus()).isEqualTo(PaymentLinkStatus.PAID);
        verifyNoInteractions(budgetsClient, stripeGateway);
        verify(paymentLinkRepository, never()).saveAndFlush(any());
    }

    @Test
    void shouldRejectExpirationWithoutCutoff() {
        assertThatThrownBy(() -> service.expireActiveLinksBefore(null))
                .isInstanceOf(PaymentExceptions.BadRequestException.class);
        verifyNoInteractions(paymentLinkRepository, budgetsClient, stripeGateway);
    }

    @Test
    void shouldRouteSubscriptionWebhookAndRecordEvent() {
        StripeWebhookEvent event = new StripeWebhookEvent(
                "evt_sub_1", "customer.subscription.updated", null, null, null, null, null,
                "sub_1", "cus_1", null, userId.toString(), "FINANCES", "MONTHLY");
        stubEvent(event);
        stubEventSave();
        when(webhookEventRepository.existsById("evt_sub_1")).thenReturn(false);
        when(subscriptionService.handlesEvent(event)).thenReturn(true);

        service.handleWebhook("payload", "sig");

        verify(subscriptionService).handleSubscriptionWebhook(event);
        verify(webhookEventRepository).saveAndFlush(any(PaymentWebhookEvent.class));
        verifyNoInteractions(paymentLinkRepository, budgetsClient);
    }

    @Test
    void shouldNotRecordSubscriptionEventWhenHandlerFails() {
        StripeWebhookEvent event = new StripeWebhookEvent(
                "evt_sub_2", "invoice.payment_failed", null, null, null, null, null,
                "sub_1", "cus_1", null, null, null, null);
        stubEvent(event);
        when(webhookEventRepository.existsById("evt_sub_2")).thenReturn(false);
        when(subscriptionService.handlesEvent(event)).thenReturn(true);
        doThrow(new PaymentExceptions.PaymentGatewayException("Stripe indisponível"))
                .when(subscriptionService).handleSubscriptionWebhook(event);

        assertThatThrownBy(() -> service.handleWebhook("payload", "sig"))
                .isInstanceOf(PaymentExceptions.PaymentGatewayException.class);

        verify(subscriptionService).handleSubscriptionWebhook(event);
        verify(webhookEventRepository, never()).saveAndFlush(any());
        verifyNoInteractions(paymentLinkRepository, budgetsClient);
    }

    private StripeWebhookEvent connectEvent(
            String eventId,
            String eventType,
            String paymentLinkId,
            String connectedAccountId
    ) {
        return new StripeWebhookEvent(
                eventId, eventType, paymentLinkId, "paid", 12345L, "brl", "complete",
                null, null, null, null, null, null,
                connectedAccountId, null, null, null, null, List.of(), null, null, null);
    }

    @Test
    void shouldRouteAccountUpdatedConnectWebhookAndRecordEvent() {
        StripeWebhookEvent event = connectEvent(
                "evt_acct_updated", "account.updated", null, "acct_1");
        when(stripeGateway.verifyAndParseConnectWebhook("payload", "sig")).thenReturn(event);
        when(webhookEventRepository.existsById("evt_acct_updated")).thenReturn(false);
        stubEventSave();

        service.handleConnectWebhook("payload", "sig");

        verify(connectService).syncFromWebhook(event);
        verify(webhookEventRepository).saveAndFlush(any(PaymentWebhookEvent.class));
        verifyNoInteractions(paymentLinkRepository, budgetsClient);
    }

    @Test
    void shouldRouteMatchingPaymentEventFromConnectWebhook() {
        PaymentLink link = existingLink(PaymentLinkStatus.ACTIVE);
        link.setStripeAccountId("acct_1");
        StripeWebhookEvent event = connectEvent(
                "evt_connect_paid", "checkout.session.completed", "plink_existing", "acct_1");
        when(stripeGateway.verifyAndParseConnectWebhook("payload", "sig")).thenReturn(event);
        when(webhookEventRepository.existsById("evt_connect_paid")).thenReturn(false);
        when(paymentLinkRepository.findByStripePaymentLinkId("plink_existing"))
                .thenReturn(Optional.of(link));
        when(paymentLinkRepository.saveAndFlush(link)).thenReturn(link);
        stubEventSave();

        service.handleConnectWebhook("payload", "sig");

        assertThat(link.getStatus()).isEqualTo(PaymentLinkStatus.PAID);
        verify(budgetsClient).notifyPaymentStatus(any());
        verify(webhookEventRepository).saveAndFlush(any(PaymentWebhookEvent.class));
    }

    @Test
    void shouldIgnorePaymentEventFromAnotherConnectedAccount() {
        PaymentLink link = existingLink(PaymentLinkStatus.ACTIVE);
        link.setStripeAccountId("acct_1");
        StripeWebhookEvent event = connectEvent(
                "evt_other_acct", "checkout.session.completed", "plink_existing", "acct_other");
        when(stripeGateway.verifyAndParseConnectWebhook("payload", "sig")).thenReturn(event);
        when(webhookEventRepository.existsById("evt_other_acct")).thenReturn(false);
        when(paymentLinkRepository.findByStripePaymentLinkId("plink_existing"))
                .thenReturn(Optional.of(link));
        stubEventSave();

        service.handleConnectWebhook("payload", "sig");

        assertThat(link.getStatus()).isEqualTo(PaymentLinkStatus.ACTIVE);
        verify(paymentLinkRepository, never()).saveAndFlush(any());
        verifyNoInteractions(budgetsClient);
        verify(webhookEventRepository).saveAndFlush(any(PaymentWebhookEvent.class));
    }

    @Test
    void shouldRouteStudyCreditWebhookAndRecordEvent() {
        StripeWebhookEvent event = new StripeWebhookEvent(
                "evt_study_1", "checkout.session.completed", "plink_study", "paid", 500L, "brl", "complete");
        stubEvent(event);
        stubEventSave();
        when(webhookEventRepository.existsById("evt_study_1")).thenReturn(false);
        when(paymentLinkRepository.findByStripePaymentLinkId("plink_study")).thenReturn(Optional.empty());
        when(studyCreditService.handleWebhookEvent(event, "PAID", "plink_study")).thenReturn(true);

        service.handleWebhook("payload", "sig");

        verify(studyCreditService).handleWebhookEvent(event, "PAID", "plink_study");
        verify(webhookEventRepository).saveAndFlush(any(PaymentWebhookEvent.class));
        verifyNoInteractions(budgetsClient);
        verify(paymentLinkRepository, never()).saveAndFlush(any());
    }

    @Test
    void shouldNotRecordStudyWebhookWhenStudyCallbackFailsAndAllowIdempotentRetry() {
        StripeWebhookEvent event = new StripeWebhookEvent(
                "evt_study_2", "checkout.session.completed", "plink_study", "paid", 500L, "brl", "complete");
        stubEvent(event);
        when(webhookEventRepository.existsById("evt_study_2")).thenReturn(false);
        when(paymentLinkRepository.findByStripePaymentLinkId("plink_study")).thenReturn(Optional.empty());
        when(studyCreditService.handleWebhookEvent(event, "PAID", "plink_study"))
                .thenThrow(new PaymentExceptions.StudyCallbackException("HTTP 500"))
                .thenReturn(true);

        assertThatThrownBy(() -> service.handleWebhook("payload", "sig"))
                .isInstanceOf(PaymentExceptions.StudyCallbackException.class);
        verify(webhookEventRepository, never()).saveAndFlush(any());

        stubEventSave();
        service.handleWebhook("payload", "sig");

        verify(studyCreditService, org.mockito.Mockito.times(2))
                .handleWebhookEvent(event, "PAID", "plink_study");
        verify(webhookEventRepository).saveAndFlush(any(PaymentWebhookEvent.class));
    }

    @Test
    void shouldIgnoreDuplicateConnectWebhookEvent() {
        StripeWebhookEvent event = connectEvent(
                "evt_dup_connect", "account.updated", null, "acct_1");
        when(stripeGateway.verifyAndParseConnectWebhook("payload", "sig")).thenReturn(event);
        when(webhookEventRepository.existsById("evt_dup_connect")).thenReturn(true);

        service.handleConnectWebhook("payload", "sig");

        verify(webhookEventRepository, never()).saveAndFlush(any());
        verifyNoInteractions(connectService, paymentLinkRepository, budgetsClient);
    }

    @Test
    void shouldRejectConnectWebhookEventWithoutIdOrType() {
        StripeWebhookEvent event = connectEvent(
                " ", "account.updated", null, "acct_1");
        when(stripeGateway.verifyAndParseConnectWebhook("payload", "sig")).thenReturn(event);

        assertThatThrownBy(() -> service.handleConnectWebhook("payload", "sig"))
                .isInstanceOf(PaymentExceptions.InvalidWebhookPayloadException.class);

        verifyNoInteractions(webhookEventRepository, connectService, paymentLinkRepository);
    }

    @Test
    void shouldIncludeStudyCreditExpirationsInCutoffJob() {
        Instant cutoff = Instant.parse("2026-01-01T00:00:00Z");
        when(paymentLinkRepository.findByStatusAndCreatedDateBefore(
                PaymentLinkStatus.ACTIVE, cutoff)).thenReturn(List.of());
        when(studyCreditService.expirePendingBefore(cutoff)).thenReturn(2);

        int expired = service.expireActiveLinksBefore(cutoff);

        assertThat(expired).isEqualTo(2);
        verify(studyCreditService).expirePendingBefore(cutoff);
    }
}
