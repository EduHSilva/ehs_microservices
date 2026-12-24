package com.edu.silva.payments.repositories;

import com.edu.silva.payments.domain.entities.StripeCustomer;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface StripeCustomerRepository extends JpaRepository<StripeCustomer, UUID> {

    Optional<StripeCustomer> findByUserId(UUID userId);

    Optional<StripeCustomer> findByStripeCustomerId(String stripeCustomerId);
}
