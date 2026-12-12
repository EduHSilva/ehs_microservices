package com.edu.silva.study.domain.dto.responses

import java.util.Date
import java.util.UUID

data class FlashcardResponseDTO(
    val id: UUID,
    val deckId: UUID?,
    val front: String,
    val back: String,
    val dueDate: Date,
    val intervalDays: Int,
    val easeFactor: Double,
    val repetitions: Int,
    val lastReviewedAt: Date?
)
