package com.edu.silva.study.domain.dto.requests

import jakarta.validation.constraints.NotBlank

data class FlashcardReviewRequestDTO(
    @field:NotBlank val quality: String
)
