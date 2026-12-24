package com.edu.silva.payments.repositories;

import com.edu.silva.payments.domain.entities.PaymentLink;
import com.edu.silva.payments.domain.enums.PaymentLinkStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaymentLinkRepository extends JpaRepository<PaymentLink, UUID> {

    Optional<PaymentLink> findByStripePaymentLinkId(String stripePaymentLinkId);

    List<PaymentLink> findByStatusAndCreatedDateBefore(PaymentLinkStatus status, Instant cutoff);

    Optional<PaymentLink> findFirstByBudgetIdAndUserIdOrderByCreatedDateDesc(UUID budgetId, UUID userId);

    Optional<PaymentLink> findFirstByBudgetIdAndUserIdAndStatusOrderByCreatedDateDesc(
            UUID budgetId, UUID userId, PaymentLinkStatus status);

    List<PaymentLink> findByBudgetIdAndUserIdAndStatusIn(
            UUID budgetId, UUID userId, List<PaymentLinkStatus> statuses);
}
