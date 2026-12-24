package com.edu.silva.study.domain.entities

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.UpdateTimestamp
import java.util.Date
import java.util.UUID

@Entity
@Table(
    name = "study_monthly_usage",
    uniqueConstraints = [
        UniqueConstraint(
            name = "uk_study_monthly_usage_user_feature_month",
            columnNames = ["user_id", "feature", "usage_month"]
        )
    ]
)
class StudyMonthlyUsage(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    var id: UUID? = null,

    @Column(name = "user_id", nullable = false)
    var userId: UUID? = null,

    @Column(nullable = false, length = 40)
    var feature: String = "",

    @Column(name = "usage_month", nullable = false, length = 7)
    var month: String = "",
    @Column(name = "used_count", nullable = false)
    var usedCount: Int = 0,

    @CreationTimestamp
    @Column(name = "created_date")
    var createdDate: Date? = null,

    @UpdateTimestamp
    @Column(name = "updated_date")
    var updatedDate: Date? = null
)
