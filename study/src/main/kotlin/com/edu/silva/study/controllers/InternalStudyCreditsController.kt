package com.edu.silva.study.controllers

import com.edu.silva.study.domain.dto.requests.StudyCreditConfirmRequestDTO
import com.edu.silva.study.domain.dto.responses.StudyCreditConfirmResponseDTO
import com.edu.silva.study.services.StudyCreditsService
import io.swagger.v3.oas.annotations.Hidden
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/**
 * Callback interno do payments para confirmar compra de crédito paga.
 * Protegido por InternalTokenFilter (X-Internal-Token, tempo constante).
 */
@Hidden
@RestController
@RequestMapping("/internal/study/credits")
class InternalStudyCreditsController(
    private val creditsService: StudyCreditsService
) {

    @PostMapping("/confirm")
    fun confirm(
        @RequestBody(required = false) request: StudyCreditConfirmRequestDTO?
    ): ResponseEntity<StudyCreditConfirmResponseDTO> {
        return ResponseEntity.ok(creditsService.confirmPurchase(request))
    }
}
