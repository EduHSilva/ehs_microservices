package com.edu.silva.study.domain.dto.responses

import java.util.Date
import java.util.UUID

data class FlashcardAudioResponseDTO(
    val provider: String,
    val fileId: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long
)

data class FlashcardResponseDTO(
    val id: UUID,
    val deckId: UUID?,
    val front: String,
    val back: String,
    val dueDate: Date,
    val intervalDays: Int,
    val easeFactor: Double,
    val repetitions: Int,
    val lastReviewedAt: Date?,
    val audio: FlashcardAudioResponseDTO? = null
)
