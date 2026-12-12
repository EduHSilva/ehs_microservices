package com.edu.silva.study.domain.dto.requests

import jakarta.validation.constraints.NotBlank
import java.util.Date

data class FlashcardRequestDTO(
    @field:NotBlank val front: String,
    @field:NotBlank val back: String,
    val dueDate: Date? = null
)
