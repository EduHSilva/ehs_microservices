package com.edu.silva.payments.repositories;

import com.edu.silva.payments.domain.entities.StudyCreditPurchase;
import com.edu.silva.payments.domain.enums.StudyCreditPurchaseStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StudyCreditPurchaseRepository extends JpaRepository<StudyCreditPurchase, UUID> {

    Optional<StudyCreditPurchase> findByStripePaymentLinkId(String stripePaymentLinkId);

    Optional<StudyCreditPurchase> findFirstByUserIdAndStatusOrderByCreatedDateDesc(
            UUID userId, StudyCreditPurchaseStatus status);

    List<StudyCreditPurchase> findByStatusAndCreatedDateBefore(
            StudyCreditPurchaseStatus status, Instant cutoff);
}
