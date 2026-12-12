package com.edu.silva.study.domain.dto.requests

import jakarta.validation.constraints.NotBlank

data class FlashcardDeckRequestDTO(
    @field:NotBlank val name: String,
    val description: String? = null
)
