package com.edu.silva.study.domain.dto.responses

import java.util.UUID

data class FlashcardDeckResponseDTO(
    val id: UUID,
    val name: String,
    val description: String?,
    val cards: List<FlashcardResponseDTO>,
    val dueCount: Long
)
