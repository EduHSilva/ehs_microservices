package com.edu.silva.shops.domain.entities;

import com.edu.silva.shops.domain.enums.FinanceSyncStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "purchase_lists",
        indexes = @Index(name = "idx_purchase_lists_user_date", columnList = "user_id, list_date"))
public class PurchaseList implements Serializable {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(nullable = false, length = 255)
    private String title;

    @Column(name = "list_date", nullable = false)
    private LocalDate date;

    @Column(length = 255)
    private String store;

    @Column(length = 1000)
    private String notes;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "finance_sync_status", nullable = false, length = 20)
    private FinanceSyncStatus financeSyncStatus = FinanceSyncStatus.NONE;

    @Column(name = "finance_transaction_id")
    private UUID financeTransactionId;

    @Column(name = "finance_sync_error", length = 500)
    private String financeSyncError;

    @Column(name = "finance_synced_at")
    private Instant financeSyncedAt;

    @Column(name = "finance_account_id", length = 80)
    private String financeAccountId;

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (createdAt == null) {
            createdAt = now;
        }
        if (updatedAt == null) {
            updatedAt = now;
        }
        if (financeSyncStatus == null) {
            financeSyncStatus = FinanceSyncStatus.NONE;
        }
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }
}
