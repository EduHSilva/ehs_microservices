package com.edu.silva.payments.domain.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import com.edu.silva.payments.domain.enums.PaymentLinkStatus;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
        name = "payment_links",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_payment_links_stripe_id",
                columnNames = "stripe_payment_link_id"
        )
)
@Getter
@Setter
@NoArgsConstructor
public class PaymentLink {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "budget_id", nullable = false, updatable = false)
    private UUID budgetId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "approval_token")
    private UUID approvalToken;

    @Column(name = "client_name", length = 255)
    private String clientName;

    @Column(name = "client_email", length = 255)
    private String clientEmail;

    @Column(name = "stripe_payment_link_id", nullable = false, length = 255)
    private String stripePaymentLinkId;

    @Column(name = "url", nullable = false, columnDefinition = "TEXT")
    private String url;

    @Column(name = "amount_cents", nullable = false)
    private Long amountCents;

    @Column(name = "base_amount_cents", nullable = false)
    private Long baseAmountCents;

    @Column(name = "fee_amount_cents", nullable = false)
    private Long feeAmountCents = 0L;

    @Column(name = "stripe_account_id", length = 255)
    private String stripeAccountId;

    @Column(name = "currency", nullable = false, length = 3)
    private String currency = "BRL";

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private PaymentLinkStatus status = PaymentLinkStatus.ACTIVE;

    @Column(name = "paid_at")
    private Instant paidAt;

    @CreationTimestamp
    @Column(name = "created_date", nullable = false, updatable = false)
    private Instant createdDate;

    @UpdateTimestamp
    @Column(name = "updated_date")
    private Instant updatedDate;
}
