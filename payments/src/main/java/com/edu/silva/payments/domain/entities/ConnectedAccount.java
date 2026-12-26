package com.edu.silva.payments.domain.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Entity
@Table(
        name = "connected_accounts",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_connected_accounts_user_id", columnNames = "user_id"),
                @UniqueConstraint(name = "uk_connected_accounts_stripe_id", columnNames = "stripe_account_id")
        }
)
@Getter
@Setter
@NoArgsConstructor
public class ConnectedAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "stripe_account_id", nullable = false, length = 255)
    private String stripeAccountId;

    @Column(name = "charges_enabled", nullable = false)
    private boolean chargesEnabled;

    @Column(name = "payouts_enabled", nullable = false)
    private boolean payoutsEnabled;

    @Column(name = "details_submitted", nullable = false)
    private boolean detailsSubmitted;

    @Column(name = "requirements_due", columnDefinition = "TEXT")
    private String requirementsDue;

    @Column(name = "disabled_reason", length = 255)
    private String disabledReason;

    @Column(name = "country", length = 2)
    private String country;

    @Column(name = "email", length = 255)
    private String email;

    @CreationTimestamp
    @Column(name = "created_date", nullable = false, updatable = false)
    private Instant createdDate;

    @UpdateTimestamp
    @Column(name = "updated_date")
    private Instant updatedDate;

    public boolean ready() {
        return chargesEnabled && payoutsEnabled;
    }

    public List<String> requirements() {
        if (requirementsDue == null || requirementsDue.isBlank()) {
            return List.of();
        }
        return List.of(requirementsDue.split(","));
    }

    public void setRequirements(List<String> requirements) {
        this.requirementsDue = requirements == null || requirements.isEmpty()
                ? null
                : String.join(",", requirements);
    }
}
