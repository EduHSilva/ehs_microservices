package com.edu.silva.study.controllers

import com.edu.silva.common.DefaultResponse
import com.edu.silva.study.domain.dto.requests.SimulationGenerateRequestDTO
import com.edu.silva.study.domain.dto.responses.SimulationResponseDTO
import com.edu.silva.study.services.SimulationService
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController

private const val BASE_URL = "/simulations"

@RestController
class SimulationController(
    private val service: SimulationService
) {

    @PostMapping("$BASE_URL/generate")
    fun generate(@RequestBody request: SimulationGenerateRequestDTO): ResponseEntity<DefaultResponse<SimulationResponseDTO>> {
        val result = service.generate(request)
        return ResponseEntity.ok(DefaultResponse("Simulation generated successfully", result))
    }
}
