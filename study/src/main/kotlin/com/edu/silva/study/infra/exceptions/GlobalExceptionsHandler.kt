package com.edu.silva.study.infra.exceptions

import com.edu.silva.common.DefaultResponse
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.multipart.MaxUploadSizeExceededException

@RestControllerAdvice
class GlobalExceptionsHandler {

    private val log = LoggerFactory.getLogger(javaClass)

    @ExceptionHandler(EntityNotFoundException::class)
    fun handleEntityNotFound(ex: EntityNotFoundException): ResponseEntity<DefaultResponse<Void>> {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(DefaultResponse<Void>(ex.message))
    }

    @ExceptionHandler(InvalidRequestException::class)
    fun handleInvalidRequest(ex: InvalidRequestException): ResponseEntity<DefaultResponse<Void>> {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(DefaultResponse<Void>(ex.message))
    }

    @ExceptionHandler(MaxUploadSizeExceededException::class)
    fun handleMaxUploadSize(ex: MaxUploadSizeExceededException): ResponseEntity<DefaultResponse<Void>> {
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
            .body(DefaultResponse<Void>("O arquivo passa do limite de 20 MB. Envie um documento menor."))
    }

    @ExceptionHandler(HttpMessageNotReadableException::class, MethodArgumentNotValidException::class)
    fun handleBadRequest(ex: Exception): ResponseEntity<DefaultResponse<Void>> {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(DefaultResponse<Void>("Invalid request"))
    }

    @ExceptionHandler(RuntimeException::class)
    fun handleGeneric(ex: RuntimeException): ResponseEntity<DefaultResponse<Void>> {
        log.error("Unexpected error", ex)
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(DefaultResponse<Void>("Internal server error"))
    }
}
