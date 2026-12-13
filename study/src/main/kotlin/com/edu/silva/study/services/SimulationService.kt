package com.edu.silva.study.services

import com.edu.silva.study.domain.dto.requests.SimulationGenerateRequestDTO
import com.edu.silva.study.domain.dto.responses.SimulationResponseDTO

interface SimulationService {
    fun generate(request: SimulationGenerateRequestDTO): SimulationResponseDTO
}
