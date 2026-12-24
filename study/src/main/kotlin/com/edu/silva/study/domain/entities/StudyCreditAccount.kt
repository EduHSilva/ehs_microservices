package com.edu.silva.study.domain.entities

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.UpdateTimestamp
import java.util.Date
import java.util.UUID

@Entity
@Table(name = "study_credit_accounts")
class StudyCreditAccount(
    @Id
    @Column(name = "user_id", nullable = false)
    var userId: UUID? = null,

    @Column(nullable = false)
    var balance: Int = 0,

    @CreationTimestamp
    @Column(name = "created_date")
    var createdDate: Date? = null,

    @UpdateTimestamp
    @Column(name = "updated_date")
    var updatedDate: Date? = null
)
