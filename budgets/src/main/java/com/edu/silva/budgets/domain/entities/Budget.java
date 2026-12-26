package com.edu.silva.budgets.domain.entities;

import com.edu.silva.budgets.domain.enums.BudgetStatus;
import com.edu.silva.budgets.domain.enums.FinanceSyncStatus;
import com.edu.silva.budgets.domain.enums.PaymentStatus;
import jakarta.persistence.*;
import jakarta.persistence.CascadeType;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;
import org.hibernate.annotations.*;

import java.io.Serializable;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.UUID;

@Data
@Entity
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "budgets")
@SQLDelete(sql = "UPDATE budgets SET status = 'DELETED' WHERE id=?")
@SQLRestriction("status <> 'DELETED'")
@FilterDef(
        name = "userFilter",
        parameters = @ParamDef(name = "userId", type = UUID.class)
)
@Filter(
        name = "userFilter",
        condition = "user_id = :userId"
)
@ToString(exclude = {"items", "client"})
public class Budget implements Serializable {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @CreationTimestamp
    private Date createdDate;
    @UpdateTimestamp
    private Date updatedDate;
    private String title;
    @Column(length = 1000)
    private String description;
    @Column(length = 1000)
    private String terms;
    @Column(length = 1000)
    private String observations;
    private int validate;
    @Enumerated(EnumType.STRING)
    private BudgetStatus status;
    @ManyToOne
    private Client client;
    @Column(name = "user_id")
    private UUID userId;
    @Column(name = "kanban_order")
    private Integer kanbanOrder;

    /**
     * Token do link público de aprovação. É gerado na criação e só muda quando
     * o dono regenera o link; a expiração fica em {@link #approvalTokenExpiresAt}.
     */
    @Column(name = "approval_token", unique = true)
    private UUID approvalToken;

    @Column(name = "approval_token_expires_at")
    private Instant approvalTokenExpiresAt;

    @OneToMany(mappedBy = "budget", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<Item> items = new ArrayList<>();

    @Column(name = "payment_url", columnDefinition = "text")
    private String paymentUrl;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_status", nullable = false, length = 20)
    private PaymentStatus paymentStatus = PaymentStatus.NONE;

    @Column(name = "payment_link_id")
    private String paymentLinkId;

    @Column(name = "payment_amount_cents")
    private Long paymentAmountCents;

    @Column(name = "payment_base_amount_cents")
    private Long paymentBaseAmountCents;

    @Column(name = "payment_fee_amount_cents", nullable = false)
    private Long paymentFeeAmountCents = 0L;

    @Column(name = "paid_at")
    private Instant paidAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "finance_sync_status", nullable = false, length = 20)
    private FinanceSyncStatus financeSyncStatus = FinanceSyncStatus.NONE;

    @Column(name = "finance_transaction_id")
    private UUID financeTransactionId;

    @Column(name = "finance_sync_error", length = 500)
    private String financeSyncError;

    @Column(name = "finance_synced_at")
    private Instant financeSyncedAt;
}
