package com.edu.silva.study.domain.entities

import jakarta.persistence.CascadeType
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.OneToOne
import jakarta.persistence.Table
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.UpdateTimestamp
import java.util.Date
import java.util.UUID

@Entity
@Table(name = "flashcards")
class Flashcard(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    var id: UUID? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "deck_id", nullable = false)
    var deck: FlashcardDeck? = null,

    @Column(columnDefinition = "text", nullable = false)
    var front: String = "",

    @Column(columnDefinition = "text", nullable = false)
    var back: String = "",

    @Column(name = "user_id")
    var userId: UUID? = null,

    @Column(name = "due_date", nullable = false)
    var dueDate: Date = Date(),

    @Column(name = "interval_days", nullable = false)
    var intervalDays: Int = 0,

    @Column(name = "ease_factor", nullable = false)
    var easeFactor: Double = 2.5,

    @Column(name = "repetitions", nullable = false)
    var repetitions: Int = 0,

    @Column(name = "last_reviewed_at")
    var lastReviewedAt: Date? = null,

    @OneToOne(mappedBy = "flashcard", cascade = [CascadeType.ALL], orphanRemoval = true, fetch = FetchType.LAZY)
    var audio: FlashcardAudio? = null,

    @CreationTimestamp
    var createdDate: Date? = null,

    @UpdateTimestamp
    var updatedDate: Date? = null
)
