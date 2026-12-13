package com.edu.silva.study.services

import com.edu.silva.study.domain.dto.responses.ReviewReportResponseDTO

interface ReviewService {
    fun analyzeFile(fileName: String?, bytes: ByteArray): ReviewReportResponseDTO
    fun analyzeUrl(url: String): ReviewReportResponseDTO
}
