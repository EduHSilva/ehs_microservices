package com.edu.silva.study.controllers

import com.edu.silva.common.DefaultResponse
import com.edu.silva.study.domain.dto.requests.ReviewUrlRequestDTO
import com.edu.silva.study.domain.dto.responses.ReviewReportResponseDTO
import com.edu.silva.study.infra.exceptions.InvalidRequestException
import com.edu.silva.study.services.ReviewService
import jakarta.validation.Valid
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.multipart.MultipartFile

private const val BASE_URL = "/review"

@RestController
class ReviewController(
    private val service: ReviewService
) {

    @PostMapping("$BASE_URL/analyze")
    fun analyze(@RequestParam(value = "file", required = false) file: MultipartFile?): ResponseEntity<DefaultResponse<ReviewReportResponseDTO>> {
        if (file == null || file.isEmpty) throw InvalidRequestException("Envie um arquivo PDF ou Word (.docx).")
        val fileName = file.originalFilename
        if (fileName.isNullOrBlank()) throw InvalidRequestException("Envie um arquivo PDF ou Word (.docx).")
        val report = service.analyzeFile(fileName, file.bytes)
        return ResponseEntity.ok(DefaultResponse("Document analyzed successfully", report))
    }

    @PostMapping("$BASE_URL/analyze-url")
    fun analyzeUrl(@RequestBody @Valid request: ReviewUrlRequestDTO): ResponseEntity<DefaultResponse<ReviewReportResponseDTO>> {
        val report = service.analyzeUrl(request.url)
        return ResponseEntity.ok(DefaultResponse("Document analyzed successfully", report))
    }
}
