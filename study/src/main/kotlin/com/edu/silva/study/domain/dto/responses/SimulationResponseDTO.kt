package com.edu.silva.study.domain.dto.responses

data class SimulationQuestionDTO(
    val prompt: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanation: String? = null,
    val sourceNoteTitle: String? = null
)

data class SimulationResponseDTO(
    val title: String,
    val questions: List<SimulationQuestionDTO>
)
