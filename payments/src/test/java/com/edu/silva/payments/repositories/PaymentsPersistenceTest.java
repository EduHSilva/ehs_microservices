package com.edu.silva.payments.repositories;

import com.edu.silva.payments.domain.entities.PaymentLink;
import com.edu.silva.payments.domain.entities.PaymentWebhookEvent;
import com.edu.silva.payments.domain.enums.PaymentLinkStatus;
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

    @BeforeEach
    void cleanUp() {
        paymentLinkRepository.deleteAll();
        webhookEventRepository.deleteAll();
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
}
