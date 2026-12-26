package com.edu.silva.payments.exceptions;

import com.edu.silva.payments.domain.dtos.ApiError;
import jakarta.validation.ConstraintViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.stream.Collectors;

@RestControllerAdvice
public class GlobalExceptionsHandler {

    @ExceptionHandler(PaymentExceptions.BadRequestException.class)
    public ResponseEntity<ApiError> handleBadRequest(PaymentExceptions.BadRequestException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new ApiError(ex.getMessage()));
    }

    @ExceptionHandler(PaymentExceptions.UnauthorizedException.class)
    public ResponseEntity<ApiError> handleUnauthorized(PaymentExceptions.UnauthorizedException ex) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new ApiError(ex.getMessage()));
    }

    @ExceptionHandler(PaymentExceptions.ForbiddenException.class)
    public ResponseEntity<ApiError> handleForbidden(PaymentExceptions.ForbiddenException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(new ApiError(ex.getMessage()));
    }

    @ExceptionHandler(PaymentExceptions.NotFoundException.class)
    public ResponseEntity<ApiError> handleNotFound(PaymentExceptions.NotFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ApiError(ex.getMessage()));
    }

    @ExceptionHandler(PaymentExceptions.ConflictException.class)
    public ResponseEntity<ApiError> handleConflict(PaymentExceptions.ConflictException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new ApiError(ex.getMessage()));
    }

    @ExceptionHandler(PaymentExceptions.PaymentGatewayNotConfiguredException.class)
    public ResponseEntity<ApiError> handleNotConfigured(
            PaymentExceptions.PaymentGatewayNotConfiguredException ex
    ) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(new ApiError(ex.getMessage()));
    }

    @ExceptionHandler(PaymentExceptions.PaymentGatewayException.class)
    public ResponseEntity<ApiError> handleGatewayFailure(PaymentExceptions.PaymentGatewayException ex) {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(new ApiError(ex.getMessage()));
    }

    @ExceptionHandler(PaymentExceptions.InvalidWebhookSignatureException.class)
    public ResponseEntity<ApiError> handleInvalidSignature(
            PaymentExceptions.InvalidWebhookSignatureException ex
    ) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new ApiError(ex.getMessage()));
    }

    @ExceptionHandler(PaymentExceptions.InvalidWebhookPayloadException.class)
    public ResponseEntity<ApiError> handleInvalidPayload(
            PaymentExceptions.InvalidWebhookPayloadException ex
    ) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new ApiError(ex.getMessage()));
    }

    @ExceptionHandler(PaymentExceptions.BudgetCallbackException.class)
    public ResponseEntity<ApiError> handleBudgetCallbackFailure(
            PaymentExceptions.BudgetCallbackException ex
    ) {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ApiError("Falha ao notificar atualização de pagamento"));
    }

    @ExceptionHandler(PaymentExceptions.StudyCallbackException.class)
    public ResponseEntity<ApiError> handleStudyCallbackFailure(
            PaymentExceptions.StudyCallbackException ex
    ) {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ApiError("Falha ao confirmar crédito de estudo"));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleInvalidBody(MethodArgumentNotValidException ex) {
        String message = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getField() + ": " + error.getDefaultMessage())
                .collect(Collectors.joining(", "));
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new ApiError(message));
    }

    @ExceptionHandler({
            HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class,
            ConstraintViolationException.class
    })
    public ResponseEntity<ApiError> handleMalformedRequest(Exception ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ApiError("Requisição inválida"));
    }

    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<ApiError> handleGeneric(RuntimeException ex) {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ApiError("Erro interno"));
    }
}
