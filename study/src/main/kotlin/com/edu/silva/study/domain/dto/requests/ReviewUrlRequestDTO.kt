package com.edu.silva.study.domain.dto.requests

import jakarta.validation.constraints.NotBlank

data class ReviewUrlRequestDTO(
    @field:NotBlank val url: String
)
