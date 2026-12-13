package com.edu.silva.study.domain.dto.requests

import java.util.UUID

data class SimulationGenerateRequestDTO(
    val folderIds: List<UUID>? = null,
    val noteIds: List<UUID>? = null,
    val questionCount: Int? = 5,
    val difficulty: String? = "medium"
)
