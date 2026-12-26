package com.edu.silva.payments.repositories;

import com.edu.silva.payments.domain.entities.ConnectedAccount;
import com.edu.silva.payments.domain.entities.PaymentLink;
import com.edu.silva.payments.domain.entities.PaymentWebhookEvent;
import com.edu.silva.payments.domain.entities.StudyCreditPurchase;
import com.edu.silva.payments.domain.enums.PaymentLinkStatus;
import com.edu.silva.payments.domain.enums.StudyCreditPurchaseStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class PaymentsPersistenceTest {

    @Autowired
    private PaymentLinkRepository paymentLinkRepository;

    @Autowired
    private PaymentWebhookEventRepository webhookEventRepository;

    @Autowired
    private ConnectedAccountRepository connectedAccountRepository;

    @Autowired
    private StudyCreditPurchaseRepository studyCreditPurchaseRepository;

    @BeforeEach
    void cleanUp() {
        paymentLinkRepository.deleteAll();
        webhookEventRepository.deleteAll();
        connectedAccountRepository.deleteAll();
        studyCreditPurchaseRepository.deleteAll();
    }

    private PaymentLink link(UUID budgetId, UUID userId, String stripeId, PaymentLinkStatus status) {
        PaymentLink link = new PaymentLink();
        link.setBudgetId(budgetId);
        link.setUserId(userId);
        link.setApprovalToken(UUID.randomUUID());
        link.setClientName("Cliente");
        link.setClientEmail("cliente@example.com");
        link.setStripePaymentLinkId(stripeId);
        link.setUrl("https://checkout.stripe.com/c/pay/" + stripeId);
        link.setAmountCents(12345L);
        link.setBaseAmountCents(12345L);
        link.setFeeAmountCents(0L);
        link.setCurrency("BRL");
        link.setStatus(status);
        return link;
    }

    @Test
    void shouldPersistAndFindPaymentLinks() {
        UUID budgetId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        PaymentLink active = paymentLinkRepository.saveAndFlush(
                link(budgetId, userId, "plink_1", PaymentLinkStatus.ACTIVE));

        assertThat(active.getId()).isNotNull();
        assertThat(active.getCreatedDate()).isNotNull();
        assertThat(paymentLinkRepository.findByStripePaymentLinkId("plink_1"))
                .isPresent()
                .get()
                .extracting(PaymentLink::getStatus)
                .isEqualTo(PaymentLinkStatus.ACTIVE);
        assertThat(paymentLinkRepository.findFirstByBudgetIdAndUserIdAndStatusOrderByCreatedDateDesc(
                budgetId, userId, PaymentLinkStatus.ACTIVE)).isPresent();
        assertThat(paymentLinkRepository.findFirstByBudgetIdAndUserIdAndStatusOrderByCreatedDateDesc(
                budgetId, userId, PaymentLinkStatus.PAID)).isEmpty();
        assertThat(paymentLinkRepository.findByBudgetIdAndUserIdAndStatusIn(
                budgetId, userId, List.of(PaymentLinkStatus.CANCELED, PaymentLinkStatus.EXPIRED))).isEmpty();
    }

    @Test
    void shouldPersistPaidAtAndIgnoreLinksFromAnotherUser() {
        UUID budgetId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        PaymentLink paid = link(budgetId, userId, "plink_paid", PaymentLinkStatus.PAID);
        paid.setPaidAt(Instant.parse("2026-01-10T12:00:00Z"));
        paymentLinkRepository.saveAndFlush(paid);

        PaymentLink found = paymentLinkRepository
                .findFirstByBudgetIdAndUserIdAndStatusOrderByCreatedDateDesc(
                        budgetId, userId, PaymentLinkStatus.PAID)
                .orElseThrow();

        assertThat(found.getPaidAt()).isEqualTo(Instant.parse("2026-01-10T12:00:00Z"));
        assertThat(paymentLinkRepository.findFirstByBudgetIdAndUserIdOrderByCreatedDateDesc(
                budgetId, UUID.randomUUID())).isEmpty();
    }

    @Test
    void shouldPersistWebhookEventForIdempotency() {
        PaymentWebhookEvent event = webhookEventRepository.saveAndFlush(
                new PaymentWebhookEvent("evt_1", "checkout.session.completed"));

        assertThat(event.getProcessedAt()).isNotNull();
        assertThat(webhookEventRepository.existsById("evt_1")).isTrue();
        assertThat(webhookEventRepository.existsById("evt_missing")).isFalse();
    }

    @Test
    void shouldFindActiveLinksCreatedBeforeCutoff() {
        UUID budgetId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        paymentLinkRepository.saveAndFlush(
                link(budgetId, userId, "plink_active", PaymentLinkStatus.ACTIVE));
        paymentLinkRepository.saveAndFlush(
                link(budgetId, userId, "plink_paid", PaymentLinkStatus.PAID));

        List<PaymentLink> beforeFuture = paymentLinkRepository.findByStatusAndCreatedDateBefore(
                PaymentLinkStatus.ACTIVE, Instant.now().plusSeconds(60));
        assertThat(beforeFuture)
                .extracting(PaymentLink::getStripePaymentLinkId)
                .containsExactly("plink_active");

        assertThat(paymentLinkRepository.findByStatusAndCreatedDateBefore(
                PaymentLinkStatus.ACTIVE, Instant.now().minusSeconds(3600))).isEmpty();
    }

    @Test
    void shouldPersistConnectedAccountAndFindByUserAndStripeId() {
        UUID userId = UUID.randomUUID();
        ConnectedAccount account = new ConnectedAccount();
        account.setUserId(userId);
        account.setStripeAccountId("acct_persist");
        account.setChargesEnabled(true);
        account.setPayoutsEnabled(false);
        account.setDetailsSubmitted(true);
        account.setRequirements(List.of("external_account", "business_profile.url"));
        account.setDisabledReason("requirements.past_due");
        account.setCountry("BR");
        account.setEmail("owner@example.com");

        ConnectedAccount saved = connectedAccountRepository.saveAndFlush(account);

        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getCreatedDate()).isNotNull();
        assertThat(connectedAccountRepository.findByUserId(userId))
                .isPresent()
                .get()
                .satisfies(found -> {
                    assertThat(found.getStripeAccountId()).isEqualTo("acct_persist");
                    assertThat(found.ready()).isFalse();
                    assertThat(found.requirements())
                            .containsExactly("external_account", "business_profile.url");
                    assertThat(found.getDisabledReason()).isEqualTo("requirements.past_due");
                });
        assertThat(connectedAccountRepository.findByStripeAccountId("acct_persist"))
                .isPresent();
        assertThat(connectedAccountRepository.findByStripeAccountId("acct_missing")).isEmpty();
    }

    @Test
    void shouldPersistStudyCreditPurchasesAndQueryByIdempotencyKeys() {
        UUID userId = UUID.randomUUID();
        StudyCreditPurchase purchase = new StudyCreditPurchase();
        purchase.setUserId(userId);
        purchase.setStripePaymentLinkId("plink_study_1");
        purchase.setUrl("https://checkout.stripe.com/c/pay/plink_study_1");
        purchase.setAmountCents(500L);
        purchase.setCurrency("BRL");
        purchase.setStatus(StudyCreditPurchaseStatus.PENDING);
        purchase = studyCreditPurchaseRepository.saveAndFlush(purchase);

        assertThat(purchase.getId()).isNotNull();
        assertThat(purchase.getCreatedDate()).isNotNull();
        assertThat(studyCreditPurchaseRepository.findByStripePaymentLinkId("plink_study_1"))
                .isPresent()
                .get()
                .extracting(StudyCreditPurchase::getStatus)
                .isEqualTo(StudyCreditPurchaseStatus.PENDING);
        assertThat(studyCreditPurchaseRepository.findFirstByUserIdAndStatusOrderByCreatedDateDesc(
                userId, StudyCreditPurchaseStatus.PENDING)).isPresent();
        assertThat(studyCreditPurchaseRepository.findFirstByUserIdAndStatusOrderByCreatedDateDesc(
                userId, StudyCreditPurchaseStatus.PAID)).isEmpty();
        assertThat(studyCreditPurchaseRepository.findByStatusAndCreatedDateBefore(
                StudyCreditPurchaseStatus.PENDING, Instant.now().plusSeconds(60))).hasSize(1);
        assertThat(studyCreditPurchaseRepository.findByStatusAndCreatedDateBefore(
                StudyCreditPurchaseStatus.PENDING, Instant.now().minusSeconds(3600))).isEmpty();
    }
}
