package com.edu.silva.study.controllers

import com.edu.silva.common.DefaultResponse
import com.edu.silva.common.PageResponse
import com.edu.silva.study.domain.dto.requests.SimulationAttemptRequestDTO
import com.edu.silva.study.domain.dto.requests.SimulationGenerateRequestDTO
import com.edu.silva.study.domain.dto.responses.SimulationAttemptResponseDTO
import com.edu.silva.study.domain.dto.responses.SimulationDetailResponseDTO
import com.edu.silva.study.domain.dto.responses.SimulationResponseDTO
import com.edu.silva.study.domain.dto.responses.SimulationSummaryResponseDTO
import com.edu.silva.study.services.SimulationService
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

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

    @GetMapping(BASE_URL)
    fun history(
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") size: Int
    ): ResponseEntity<DefaultResponse<PageResponse<SimulationSummaryResponseDTO?>?>> {
        val simulations = service.findAll(page, size)
        return ResponseEntity.ok(
            DefaultResponse.paged("Find all simulations successfully", simulations, BASE_URL)
        )
    }

    @GetMapping("$BASE_URL/{id}")
    fun one(@PathVariable id: UUID): ResponseEntity<DefaultResponse<SimulationDetailResponseDTO>> {
        return ResponseEntity.ok(
            DefaultResponse("Simulation find successfully", service.findById(id), BASE_URL, id)
        )
    }

    @PostMapping("$BASE_URL/{id}/attempts")
    fun submitAttempt(
        @PathVariable id: UUID,
        @RequestBody request: SimulationAttemptRequestDTO
    ): ResponseEntity<DefaultResponse<SimulationAttemptResponseDTO>> {
        val attempt = service.submitAttempt(id, request)
        return ResponseEntity.ok(
            DefaultResponse("Simulation attempt successfully submitted", attempt, "$BASE_URL/$id/attempts", attempt.id)
        )
    }

    @DeleteMapping("$BASE_URL/{id}")
    fun delete(@PathVariable id: UUID): ResponseEntity<DefaultResponse<Void>> {
        service.delete(id)
        return ResponseEntity.ok(
            DefaultResponse("Simulation successfully deleted", null, BASE_URL, id)
        )
    }
}
