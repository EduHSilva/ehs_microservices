package com.edu.silva.study.domain.dto.responses

data class ReviewCheckDTO(
    val label: String,
    val passed: Boolean,
    val hint: String? = null
)

data class ReviewReferenceDTO(
    val citation: String,
    val status: String,
    val hint: String? = null
)

data class ReviewReportResponseDTO(
    val documentTitle: String,
    val fileName: String? = null,
    val wordCount: Int,
    val characterCount: Int,
    val excerpt: String,
    val abntChecks: List<ReviewCheckDTO>,
    val references: List<ReviewReferenceDTO>,
    val suggestions: List<String>
)
