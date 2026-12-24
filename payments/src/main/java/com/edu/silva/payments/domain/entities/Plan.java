package com.edu.silva.payments.domain.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;

@Entity
@Table(name = "plans")
@Getter
@Setter
@NoArgsConstructor
public class Plan {

    @Id
    @Column(name = "code", nullable = false, length = 40)
    private String code;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "description", length = 255)
    private String description;

    @Column(name = "price_monthly_cents", nullable = false)
    private Long priceMonthlyCents;

    @Column(name = "price_quarterly_cents", nullable = false)
    private Long priceQuarterlyCents;

    @Column(name = "price_yearly_cents", nullable = false)
    private Long priceYearlyCents;

    @Column(name = "trial_days", nullable = false)
    private Integer trialDays = 3;

    /** Lista CSV de apps concedidos no plano (ex.: {@code FINANCES,BUDGETS}). */
    @Column(name = "entitled_apps", nullable = false, length = 255)
    private String entitledApps;

    @Column(name = "active", nullable = false)
    private Boolean active = true;

    @Column(name = "sort_order", nullable = false)
    private Integer sortOrder = 0;

    @CreationTimestamp
    @Column(name = "created_date", nullable = false, updatable = false)
    private Instant createdDate;

    @UpdateTimestamp
    @Column(name = "updated_date", nullable = false)
    private Instant updatedDate;
}
