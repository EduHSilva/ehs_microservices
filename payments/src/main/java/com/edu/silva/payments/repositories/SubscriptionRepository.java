package com.edu.silva.payments.repositories;

import com.edu.silva.payments.domain.entities.Subscription;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SubscriptionRepository
        extends JpaRepository<Subscription, UUID>, JpaSpecificationExecutor<Subscription> {

    Optional<Subscription> findByStripeSubscriptionId(String stripeSubscriptionId);

    Optional<Subscription> findByStripeCheckoutSessionId(String stripeCheckoutSessionId);

    List<Subscription> findByUserIdOrderByCreatedDateDesc(UUID userId);
}
