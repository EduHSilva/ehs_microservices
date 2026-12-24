package com.edu.silva.study.domain.dto.responses

import java.util.Date
import java.util.UUID

data class SimulationQuestionDTO(
    val prompt: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanation: String? = null,
    val sourceNoteTitle: String? = null
)

data class SimulationResponseDTO(
    val title: String,
    val questions: List<SimulationQuestionDTO>,
    val id: UUID? = null,
    val difficulty: String? = null,
    val createdAt: Date? = null
)

data class SimulationSummaryResponseDTO(
    val id: UUID,
    val title: String,
    val difficulty: String,
    val questionCount: Int,
    val createdAt: Date?,
    val attemptsCount: Long = 0,
    val bestCorrect: Int? = null,
    val lastCorrect: Int? = null,
    val lastAttemptAt: Date? = null
)

data class SimulationAttemptResponseDTO(
    val id: UUID,
    val simulationId: UUID,
    val correct: Int,
    val total: Int,
    val answers: List<Int?>,
    val submittedAt: Date
)

data class SimulationDetailResponseDTO(
    val id: UUID,
    val title: String,
    val difficulty: String,
    val questionCount: Int,
    val createdAt: Date?,
    val questions: List<SimulationQuestionDTO>,
    val attempts: List<SimulationAttemptResponseDTO>
)
