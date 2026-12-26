package com.edu.silva.study.controllers

import com.edu.silva.common.DefaultResponse
import com.edu.silva.study.domain.dto.requests.StudyCreditPurchaseRequestDTO
import com.edu.silva.study.domain.dto.responses.StudyCreditPurchaseResponseDTO
import com.edu.silva.study.domain.dto.responses.StudyCreditsSummaryDTO
import com.edu.silva.study.services.StudyCreditsService
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/credits")
class StudyCreditsController(
    private val creditsService: StudyCreditsService
) {

    @GetMapping
    fun getCredits(): ResponseEntity<DefaultResponse<StudyCreditsSummaryDTO>> {
        val summary = creditsService.getSummary()
        return ResponseEntity.ok(
            DefaultResponse<StudyCreditsSummaryDTO>("Credits retrieved successfully", summary)
        )
    }

    @PostMapping("/purchase")
    fun createPurchase(
        @RequestBody(required = false) request: StudyCreditPurchaseRequestDTO?
    ): ResponseEntity<DefaultResponse<StudyCreditPurchaseResponseDTO>> {
        val purchase = creditsService.createPurchase(request)
        return ResponseEntity.ok(
            DefaultResponse<StudyCreditPurchaseResponseDTO>(
                "Credit purchase created successfully",
                purchase
            )
        )
    }
}
