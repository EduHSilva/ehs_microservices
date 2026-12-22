package com.edu.silva.study.domain.dto.requests

import jakarta.validation.Valid
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.util.Date

data class FlashcardAudioRequestDTO(
    @field:NotBlank val provider: String,
    @field:NotBlank @field:Size(max = 255) val fileId: String,
    @field:NotBlank @field:Size(max = 255) val name: String,
    @field:NotBlank @field:Size(max = 100) val mimeType: String,
    @field:Min(1) val sizeBytes: Long
)

data class FlashcardRequestDTO(
    @field:NotBlank val front: String,
    @field:NotBlank val back: String,
    val dueDate: Date? = null,
    @field:Valid val audio: FlashcardAudioRequestDTO? = null
)
