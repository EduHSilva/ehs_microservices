package com.edu.silva.study.services

import com.edu.silva.study.domain.dto.requests.SimulationAttemptRequestDTO
import com.edu.silva.study.domain.dto.requests.SimulationGenerateRequestDTO
import com.edu.silva.study.domain.dto.responses.SimulationAttemptResponseDTO
import com.edu.silva.study.domain.dto.responses.SimulationDetailResponseDTO
import com.edu.silva.study.domain.dto.responses.SimulationResponseDTO
import com.edu.silva.study.domain.dto.responses.SimulationSummaryResponseDTO
import org.springframework.data.domain.Page
import java.util.UUID

interface SimulationService {
    fun generate(request: SimulationGenerateRequestDTO): SimulationResponseDTO
    fun findAll(page: Int, size: Int): Page<SimulationSummaryResponseDTO>
    fun findById(id: UUID?): SimulationDetailResponseDTO
    fun submitAttempt(id: UUID?, request: SimulationAttemptRequestDTO?): SimulationAttemptResponseDTO
    fun delete(id: UUID?)
}
