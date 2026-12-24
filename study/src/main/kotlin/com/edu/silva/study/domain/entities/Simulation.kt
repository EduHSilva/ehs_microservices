package com.edu.silva.study.domain.entities

import jakarta.persistence.CascadeType
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.OneToMany
import jakarta.persistence.Table
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.UpdateTimestamp
import java.util.Date
import java.util.UUID

@Entity
@Table(name = "simulations")
class Simulation(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    var id: UUID? = null,

    @Column(name = "user_id", nullable = false)
    var userId: UUID? = null,

    @Column(nullable = false)
    var title: String = "",

    @Column(nullable = false)
    var difficulty: String = "medium",

    @Column(name = "question_count", nullable = false)
    var questionCount: Int = 0,

    @Column(name = "questions", columnDefinition = "text", nullable = false)
    var questionsJson: String = "[]",

    @OneToMany(mappedBy = "simulation", cascade = [CascadeType.ALL], orphanRemoval = true)
    var attempts: MutableList<SimulationAttempt> = mutableListOf(),

    @CreationTimestamp
    @Column(name = "created_date")
    var createdDate: Date? = null,

    @UpdateTimestamp
    @Column(name = "updated_date")
    var updatedDate: Date? = null
)
