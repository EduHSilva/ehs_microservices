package com.edu.silva.study.controllers

import com.edu.silva.common.DefaultResponse
import com.edu.silva.study.domain.dto.requests.StudyCreditPurchaseRequestDTO
import com.edu.silva.study.domain.dto.responses.StudyCreditPurchaseResponseDTO
import com.edu.silva.study.domain.dto.responses.StudyCreditsSummaryDTO
import com.edu.silva.study.services.StudyCreditsService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@Tag(name = "Credits", description = "Cotas mensais do plano free e créditos avulsos do Estudo")
@RestController
@RequestMapping("/credits")
class StudyCreditsController(
    private val creditsService: StudyCreditsService
) {

    @Operation(
        summary = "Get monthly usage and credit balance",
        description = "Retorna o uso do mês corrente no fuso configurado (padrão America/Sao_Paulo), "
            + "os limites free de revisão ABNT e simulação, o saldo de créditos avulsos e o preço do crédito em centavos. "
            + "ADMIN não é limitado pelas cotas."
    )
    @GetMapping
    fun getCredits(): ResponseEntity<DefaultResponse<StudyCreditsSummaryDTO>> {
        val summary = creditsService.getSummary()
        return ResponseEntity.ok(
            DefaultResponse<StudyCreditsSummaryDTO>("Credits retrieved successfully", summary)
        )
    }

    @Operation(
        summary = "Create a study credit purchase",
        description = "Cria ou reaproveita uma compra pendente de crédito avulso de estudo (R$ 5,00) "
            + "via Stripe Payment Link orquestrado pelo payments. O crédito só é confirmado após o pagamento."
    )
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
