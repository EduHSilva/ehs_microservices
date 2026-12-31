package com.edu.silva.study.domain.dto.requests

import jakarta.validation.constraints.NotBlank
import java.util.UUID

data class FolderRequestDTO (
    @NotBlank val name: String,
    val parentId: UUID? = null
)
