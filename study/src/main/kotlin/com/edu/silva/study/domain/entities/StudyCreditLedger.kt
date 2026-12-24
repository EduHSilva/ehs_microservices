package com.edu.silva.study.domain.entities

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import org.hibernate.annotations.CreationTimestamp
import java.util.Date
import java.util.UUID

@Entity
@Table(
    name = "study_credit_ledger",
    uniqueConstraints = [
        UniqueConstraint(name = "uk_study_credit_ledger_purchase", columnNames = ["purchase_id"])
    ]
)
class StudyCreditLedger(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    var id: UUID? = null,

    @Column(name = "user_id", nullable = false)
    var userId: UUID? = null,

    @Column(nullable = false)
    var delta: Int = 0,

    @Column(nullable = false, length = 20)
    var type: String = "",

    @Column(length = 40)
    var feature: String? = null,

    @Column(name = "purchase_id")
    var purchaseId: UUID? = null,

    @CreationTimestamp
    @Column(name = "created_date")
    var createdDate: Date? = null
) {
    companion object {
        const val TYPE_PURCHASE = "PURCHASE"
        const val TYPE_CONSUME = "CONSUME"
    }
}
