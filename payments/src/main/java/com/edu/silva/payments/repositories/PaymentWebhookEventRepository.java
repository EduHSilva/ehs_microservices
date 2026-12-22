package com.edu.silva.payments.repositories;

import com.edu.silva.payments.domain.entities.PaymentWebhookEvent;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentWebhookEventRepository extends JpaRepository<PaymentWebhookEvent, String> {
}
