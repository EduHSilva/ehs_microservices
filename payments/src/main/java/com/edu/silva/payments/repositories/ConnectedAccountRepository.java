package com.edu.silva.payments.repositories;

import com.edu.silva.payments.domain.entities.ConnectedAccount;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface ConnectedAccountRepository extends JpaRepository<ConnectedAccount, UUID> {
    Optional<ConnectedAccount> findByUserId(UUID userId);

    Optional<ConnectedAccount> findByStripeAccountId(String stripeAccountId);
}
