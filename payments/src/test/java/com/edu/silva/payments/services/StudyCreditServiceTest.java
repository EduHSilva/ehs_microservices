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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StudyCreditServiceTest {

    @Mock
    private StudyCreditPurchaseRepository repository;
    @Mock
    private StripePaymentGateway stripeGateway;
    @Mock
    private StudyClient studyClient;

    private StudyCreditService service;
    private UUID userId;

    @BeforeEach
    void setUp() {
        service = new StudyCreditService(repository, stripeGateway, studyClient, 500L);
        userId = UUID.randomUUID();
    }

    private StudyCreditPurchase purchase(StudyCreditPurchaseStatus status) {
        StudyCreditPurchase purchase = new StudyCreditPurchase();
        purchase.setId(UUID.randomUUID());
        purchase.setUserId(userId);
        purchase.setStripePaymentLinkId("plink_study");
        purchase.setUrl("https://checkout.stripe.com/c/pay/plink_study");
        purchase.setAmountCents(500L);
        purchase.setCurrency("BRL");
        purchase.setStatus(status);
        purchase.setCreatedDate(Instant.parse("2026-01-10T12:00:00Z"));
        if (status == StudyCreditPurchaseStatus.PAID) {
            purchase.setPaidAt(Instant.parse("2026-01-10T12:05:00Z"));
        }
        return purchase;
    }

    private void stubSaveReturnsArgument() {
        when(repository.saveAndFlush(any(StudyCreditPurchase.class))).thenAnswer(invocation -> {
            StudyCreditPurchase purchase = invocation.getArgument(0);
            if (purchase.getId() == null) {
                purchase.setId(UUID.randomUUID());
            }
            if (purchase.getCreatedDate() == null) {
                purchase.setCreatedDate(Instant.now());
            }
            return purchase;
        });
    }

    private StripeWebhookEvent event(
            String type, String stripeLinkId, String paymentStatus, Long amount, String currency) {
        return new StripeWebhookEvent(
                "evt_study_1", type, stripeLinkId, paymentStatus, amount, currency, "complete");
    }

    @Test
    void shouldCreateFixedAmountPaymentLinkAndPersistPendingPurchase() {
        when(repository.findFirstByUserIdAndStatusOrderByCreatedDateDesc(
                userId, StudyCreditPurchaseStatus.PENDING)).thenReturn(Optional.empty());
        when(stripeGateway.createPaymentLink(any())).thenReturn(
                new CreatedPaymentLink("plink_new", "https://checkout.stripe.com/c/pay/plink_new"));
        stubSaveReturnsArgument();

        StudyCreditPurchaseResponse response = service.createPurchase(
                new CreateStudyCreditPurchaseRequest(userId, "https://app.example.com/return"));

        ArgumentCaptor<CreatePaymentLinkCommand> captor =
                ArgumentCaptor.forClass(CreatePaymentLinkCommand.class);
        verify(stripeGateway).createPaymentLink(captor.capture());
        assertThat(captor.getValue().amountCents()).isEqualTo(500L);
        assertThat(captor.getValue().currency()).isEqualTo("BRL");
        assertThat(captor.getValue().returnUrl()).isEqualTo("https://app.example.com/return");

        assertThat(response.id()).isNotNull();
        assertThat(response.userId()).isEqualTo(userId);
        assertThat(response.stripePaymentLinkId()).isEqualTo("plink_new");
        assertThat(response.url()).isEqualTo("https://checkout.stripe.com/c/pay/plink_new");
        assertThat(response.amountCents()).isEqualTo(500L);
        assertThat(response.currency()).isEqualTo("BRL");
        assertThat(response.status()).isEqualTo("PENDING");
    }

    @Test
    void shouldReuseExistingPendingPurchaseWithoutCallingStripe() {
        StudyCreditPurchase pending = purchase(StudyCreditPurchaseStatus.PENDING);
        when(repository.findFirstByUserIdAndStatusOrderByCreatedDateDesc(
                userId, StudyCreditPurchaseStatus.PENDING)).thenReturn(Optional.of(pending));

        StudyCreditPurchaseResponse response = service.createPurchase(
                new CreateStudyCreditPurchaseRequest(userId, null));

        assertThat(response.id()).isEqualTo(pending.getId());
        assertThat(response.status()).isEqualTo("PENDING");
        verifyNoInteractions(stripeGateway);
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void shouldValidateRequestFieldsAndReturnUrl() {
        assertThatThrownBy(() -> service.createPurchase(null))
                .isInstanceOf(PaymentExceptions.BadRequestException.class);
        assertThatThrownBy(() -> service.createPurchase(new CreateStudyCreditPurchaseRequest(null, null)))
                .isInstanceOf(PaymentExceptions.BadRequestException.class);
        assertThatThrownBy(() -> service.createPurchase(
                new CreateStudyCreditPurchaseRequest(userId, "ftp://invalid")))
                .isInstanceOf(PaymentExceptions.BadRequestException.class);
        assertThatThrownBy(() -> service.createPurchase(
                new CreateStudyCreditPurchaseRequest(userId, "not-a-url")))
                .isInstanceOf(PaymentExceptions.BadRequestException.class);
        verifyNoInteractions(stripeGateway, repository);
    }

    @Test
    void shouldPropagateGatewayNotConfiguredWithoutPersisting() {
        when(repository.findFirstByUserIdAndStatusOrderByCreatedDateDesc(
                userId, StudyCreditPurchaseStatus.PENDING)).thenReturn(Optional.empty());
        when(stripeGateway.createPaymentLink(any()))
                .thenThrow(new PaymentExceptions.PaymentGatewayNotConfiguredException("Stripe não configurado"));

        assertThatThrownBy(() -> service.createPurchase(
                new CreateStudyCreditPurchaseRequest(userId, null)))
                .isInstanceOf(PaymentExceptions.PaymentGatewayNotConfiguredException.class);
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void shouldMarkPaidAndConfirmCreditInStudy() {
        StudyCreditPurchase pending = purchase(StudyCreditPurchaseStatus.PENDING);
        when(repository.findByStripePaymentLinkId("plink_study")).thenReturn(Optional.of(pending));
        stubSaveReturnsArgument();

        boolean handled = service.handleWebhookEvent(
                event("checkout.session.completed", "plink_study", "paid", 500L, "brl"),
                "PAID", "plink_study");

        assertThat(handled).isTrue();
        assertThat(pending.getStatus()).isEqualTo(StudyCreditPurchaseStatus.PAID);
        assertThat(pending.getPaidAt()).isNotNull();
        verify(repository).saveAndFlush(pending);

        ArgumentCaptor<StudyCreditConfirmRequest> captor =
                ArgumentCaptor.forClass(StudyCreditConfirmRequest.class);
        verify(studyClient).confirmCreditPurchase(captor.capture());
        StudyCreditConfirmRequest request = captor.getValue();
        assertThat(request.purchaseId()).isEqualTo(pending.getId());
        assertThat(request.userId()).isEqualTo(userId);
        assertThat(request.amountCents()).isEqualTo(500L);
        assertThat(request.currency()).isEqualTo("BRL");
        assertThat(request.paidAt()).isEqualTo(pending.getPaidAt().toString());
        verify(stripeGateway).deactivatePaymentLink("plink_study");
    }

    @Test
    void shouldRetryStudyCallbackWhenPurchaseAlreadyPaidWithoutDuplicatingState() {
        StudyCreditPurchase paid = purchase(StudyCreditPurchaseStatus.PAID);
        when(repository.findByStripePaymentLinkId("plink_study")).thenReturn(Optional.of(paid));

        boolean handled = service.handleWebhookEvent(
                event("checkout.session.completed", "plink_study", "paid", 500L, "brl"),
                "PAID", "plink_study");

        assertThat(handled).isTrue();
        verify(repository, never()).saveAndFlush(any());
        ArgumentCaptor<StudyCreditConfirmRequest> captor =
                ArgumentCaptor.forClass(StudyCreditConfirmRequest.class);
        verify(studyClient).confirmCreditPurchase(captor.capture());
        assertThat(captor.getValue().paidAt())
                .isEqualTo(paid.getPaidAt().toString());
    }

    @Test
    void shouldKeepPaidStateAndPropagateWhenStudyCallbackFails() {
        StudyCreditPurchase pending = purchase(StudyCreditPurchaseStatus.PENDING);
        when(repository.findByStripePaymentLinkId("plink_study")).thenReturn(Optional.of(pending));
        stubSaveReturnsArgument();
        doThrow(new PaymentExceptions.StudyCallbackException("HTTP 500"))
                .when(studyClient).confirmCreditPurchase(any());

        assertThatThrownBy(() -> service.handleWebhookEvent(
                event("checkout.session.completed", "plink_study", "paid", 500L, "brl"),
                "PAID", "plink_study"))
                .isInstanceOf(PaymentExceptions.StudyCallbackException.class);

        assertThat(pending.getStatus()).isEqualTo(StudyCreditPurchaseStatus.PAID);
        verify(repository).saveAndFlush(pending);
        verify(studyClient).confirmCreditPurchase(any());
    }

    @Test
    void shouldNotCreditOrChangeStatusWhenAmountOrCurrencyDiverges() {
        for (Long amount : new Long[]{499L, null}) {
            StudyCreditPurchase pending = purchase(StudyCreditPurchaseStatus.PENDING);
            when(repository.findByStripePaymentLinkId("plink_study")).thenReturn(Optional.of(pending));

            boolean handled = service.handleWebhookEvent(
                    event("checkout.session.completed", "plink_study", "paid", amount, "brl"),
                    "PAID", "plink_study");

            assertThat(handled).isTrue();
            assertThat(pending.getStatus()).isEqualTo(StudyCreditPurchaseStatus.PENDING);
            verifyNoInteractions(studyClient);
            verify(repository, never()).saveAndFlush(any());
        }
        for (String currency : new String[]{"usd", null}) {
            StudyCreditPurchase pending = purchase(StudyCreditPurchaseStatus.PENDING);
            when(repository.findByStripePaymentLinkId("plink_study")).thenReturn(Optional.of(pending));

            boolean handled = service.handleWebhookEvent(
                    event("checkout.session.completed", "plink_study", "paid", 500L, currency),
                    "PAID", "plink_study");

            assertThat(handled).isTrue();
            assertThat(pending.getStatus()).isEqualTo(StudyCreditPurchaseStatus.PENDING);
            verifyNoInteractions(studyClient);
            verify(repository, never()).saveAndFlush(any());
        }
    }

    @Test
    void shouldExpireAndCancelPendingPurchasesWithoutCallingStudy() {
        StudyCreditPurchase pending = purchase(StudyCreditPurchaseStatus.PENDING);
        when(repository.findByStripePaymentLinkId("plink_study")).thenReturn(Optional.of(pending));
        when(repository.saveAndFlush(pending)).thenReturn(pending);

        boolean handled = service.handleWebhookEvent(
                event("checkout.session.expired", "plink_study", "unpaid", 500L, "brl"),
                "EXPIRED", "plink_study");

        assertThat(handled).isTrue();
        assertThat(pending.getStatus()).isEqualTo(StudyCreditPurchaseStatus.EXPIRED);
        verify(stripeGateway).deactivatePaymentLink("plink_study");
        verifyNoInteractions(studyClient);

        StudyCreditPurchase second = purchase(StudyCreditPurchaseStatus.PENDING);
        when(repository.findByStripePaymentLinkId("plink_study")).thenReturn(Optional.of(second));
        when(repository.saveAndFlush(second)).thenReturn(second);

        boolean failed = service.handleWebhookEvent(
                event("checkout.session.async_payment_failed", "plink_study", "unpaid", 500L, "brl"),
                "CANCELED", "plink_study");

        assertThat(failed).isTrue();
        assertThat(second.getStatus()).isEqualTo(StudyCreditPurchaseStatus.CANCELED);
        verify(stripeGateway, org.mockito.Mockito.times(2)).deactivatePaymentLink("plink_study");
    }

    @Test
    void shouldIgnoreClosedEventsForAlreadyPaidPurchase() {
        StudyCreditPurchase paid = purchase(StudyCreditPurchaseStatus.PAID);
        when(repository.findByStripePaymentLinkId("plink_study")).thenReturn(Optional.of(paid));

        boolean handled = service.handleWebhookEvent(
                event("checkout.session.expired", "plink_study", "unpaid", 500L, "brl"),
                "EXPIRED", "plink_study");

        assertThat(handled).isTrue();
        assertThat(paid.getStatus()).isEqualTo(StudyCreditPurchaseStatus.PAID);
        verify(repository, never()).saveAndFlush(any());
        verifyNoInteractions(stripeGateway, studyClient);
    }

    @Test
    void shouldReturnFalseForUnknownPaymentLink() {
        when(repository.findByStripePaymentLinkId("plink_other")).thenReturn(Optional.empty());

        boolean handled = service.handleWebhookEvent(
                event("checkout.session.completed", "plink_other", "paid", 500L, "brl"),
                "PAID", "plink_other");

        assertThat(handled).isFalse();
        verifyNoInteractions(stripeGateway, studyClient);
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void shouldExpirePendingPurchasesBeforeCutoff() {
        Instant cutoff = Instant.parse("2026-01-01T00:00:00Z");
        StudyCreditPurchase first = purchase(StudyCreditPurchaseStatus.PENDING);
        first.setStripePaymentLinkId("plink_1");
        StudyCreditPurchase second = purchase(StudyCreditPurchaseStatus.PENDING);
        second.setStripePaymentLinkId("plink_2");
        when(repository.findByStatusAndCreatedDateBefore(
                StudyCreditPurchaseStatus.PENDING, cutoff)).thenReturn(List.of(first, second));
        when(repository.saveAndFlush(first)).thenReturn(first);
        when(repository.saveAndFlush(second)).thenReturn(second);

        int expired = service.expirePendingBefore(cutoff);

        assertThat(expired).isEqualTo(2);
        assertThat(first.getStatus()).isEqualTo(StudyCreditPurchaseStatus.EXPIRED);
        assertThat(second.getStatus()).isEqualTo(StudyCreditPurchaseStatus.EXPIRED);
        verify(stripeGateway).deactivatePaymentLink("plink_1");
        verify(stripeGateway).deactivatePaymentLink("plink_2");
        verifyNoInteractions(studyClient);
    }

    @Test
    void shouldRejectExpirationWithoutCutoff() {
        assertThatThrownBy(() -> service.expirePendingBefore(null))
                .isInstanceOf(PaymentExceptions.BadRequestException.class);
        verifyNoInteractions(repository, stripeGateway, studyClient);
    }
}
