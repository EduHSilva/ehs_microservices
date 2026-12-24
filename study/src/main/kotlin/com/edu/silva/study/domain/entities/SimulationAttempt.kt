package com.edu.silva.study.domain.entities

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.UpdateTimestamp
import java.util.Date
import java.util.UUID

@Entity
@Table(name = "simulation_attempts")
class SimulationAttempt(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    var id: UUID? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "simulation_id", nullable = false)
    var simulation: Simulation? = null,

    @Column(name = "user_id", nullable = false)
    var userId: UUID? = null,

    @Column(nullable = false)
    var correct: Int = 0,

    @Column(nullable = false)
    var total: Int = 0,

    @Column(name = "answers", columnDefinition = "text", nullable = false)
    var answersJson: String = "[]",

    @Column(name = "submitted_at", nullable = false)
    var submittedAt: Date = Date(),

    @CreationTimestamp
    @Column(name = "created_date")
    var createdDate: Date? = null,

    @UpdateTimestamp
    @Column(name = "updated_date")
    var updatedDate: Date? = null
)
