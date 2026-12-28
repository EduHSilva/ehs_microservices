package com.edu.silva.study.domain.dto.requests

import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

data class FocusRequestDTO(
    @field:Min(1, message = "Informe ao menos 1 minuto") val minutes: Int,
    @field:NotBlank(message = "Informe um título") @field:Size(max = 255, message = "O título deve ter até 255 caracteres") val title: String,
)
