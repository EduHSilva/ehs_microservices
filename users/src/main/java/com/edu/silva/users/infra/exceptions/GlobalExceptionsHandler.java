package com.edu.silva.users.infra.exceptions;

import com.edu.silva.common.DefaultResponse;
import lombok.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import jakarta.validation.ConstraintViolationException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionsHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionsHandler.class);

    @ExceptionHandler(CustomExceptions.EntityNotFoundException.class)
    public ResponseEntity<@NonNull DefaultResponse<Void>> handleEntityNotFound(CustomExceptions.EntityNotFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new DefaultResponse<Void>(ex.getMessage()));
    }

    @ExceptionHandler(CustomExceptions.InvalidTokenException.class)
    public ResponseEntity<@NonNull DefaultResponse<Void>> handleInvalidToken(CustomExceptions.InvalidTokenException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new DefaultResponse<Void>(ex.getMessage()));
    }

    @ExceptionHandler(CustomExceptions.AccountNotActiveException.class)
    public ResponseEntity<@NonNull DefaultResponse<Void>> handleAccountNotActive(CustomExceptions.AccountNotActiveException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(new DefaultResponse<Void>(ex.getMessage()));
    }

    @ExceptionHandler(CustomExceptions.AppAccessDeniedException.class)
    public ResponseEntity<@NonNull DefaultResponse<Void>> handleAppAccessDenied(CustomExceptions.AppAccessDeniedException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(new DefaultResponse<Void>(ex.getMessage()));
    }

    @ExceptionHandler(CustomExceptions.InvalidRoleException.class)
    public ResponseEntity<@NonNull DefaultResponse<Void>> handleInvalidRole(CustomExceptions.InvalidRoleException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new DefaultResponse<Void>(ex.getMessage()));
    }

    @ExceptionHandler(CustomExceptions.InvalidStatusException.class)
    public ResponseEntity<@NonNull DefaultResponse<Void>> handleInvalidStatus(CustomExceptions.InvalidStatusException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new DefaultResponse<Void>(ex.getMessage()));
    }

    @ExceptionHandler(CustomExceptions.EmailAlreadyExistsException.class)
    public ResponseEntity<@NonNull DefaultResponse<Void>> handleInvalidEmail(CustomExceptions.EmailAlreadyExistsException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new DefaultResponse<Void>(ex.getMessage()));
    }

    @ExceptionHandler(CustomExceptions.InvalidPasswordException.class)
    public ResponseEntity<@NonNull DefaultResponse<Void>> handleInvalidPassword(CustomExceptions.InvalidPasswordException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new DefaultResponse<Void>(ex.getMessage()));
    }

    @ExceptionHandler(CustomExceptions.InvalidGmailTokenException.class)
    public ResponseEntity<@NonNull DefaultResponse<Void>> handleInvalidGmailToken(CustomExceptions.InvalidGmailTokenException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new DefaultResponse<Void>(ex.getMessage()));
    }

    @ExceptionHandler(CustomExceptions.GoogleAccountNotLinkedException.class)
    public ResponseEntity<@NonNull DefaultResponse<Void>> handleGoogleAccountNotLinked(CustomExceptions.GoogleAccountNotLinkedException ex) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new DefaultResponse<Void>(ex.getMessage()));
    }

    @ExceptionHandler(CustomExceptions.GoogleLinkRequiredException.class)
    public ResponseEntity<@NonNull DefaultResponse<Map<String, String>>> handleGoogleLinkRequired(CustomExceptions.GoogleLinkRequiredException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new DefaultResponse<>(ex.getMessage(), Map.of("code", CustomExceptions.GoogleLinkRequiredException.CODE)));
    }

    @ExceptionHandler(CustomExceptions.BadRequestException.class)
    public ResponseEntity<@NonNull DefaultResponse<Void>> handleBadRequest(CustomExceptions.BadRequestException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new DefaultResponse<Void>(ex.getMessage()));
    }

    @ExceptionHandler(CustomExceptions.ConflictException.class)
    public ResponseEntity<@NonNull DefaultResponse<Void>> handleConflict(CustomExceptions.ConflictException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new DefaultResponse<Void>(ex.getMessage()));
    }

    @ExceptionHandler({BadCredentialsException.class, UsernameNotFoundException.class})
    public ResponseEntity<@NonNull DefaultResponse<Void>> handleBadCredential(RuntimeException ex) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(new DefaultResponse<Void>("E-mail/CPF ou senha inválidos"));
    }

    @ExceptionHandler({DisabledException.class, LockedException.class})
    public ResponseEntity<@NonNull DefaultResponse<Void>> handleDisabledAccount(RuntimeException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(new DefaultResponse<Void>("Conta indisponível"));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<@NonNull DefaultResponse<Void>> handleValidation(MethodArgumentNotValidException ex) {
        String message = ex.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(error -> error.getDefaultMessage() != null ? error.getDefaultMessage() : "Dados inválidos")
                .orElse("Dados inválidos");
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new DefaultResponse<Void>(message));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<@NonNull DefaultResponse<Void>> handleConstraint(ConstraintViolationException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new DefaultResponse<Void>(ex.getConstraintViolations().stream()
                        .findFirst()
                        .map(v -> v.getMessage())
                        .orElse("Dados inválidos")));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<@NonNull DefaultResponse<Void>> handleUnreadable(HttpMessageNotReadableException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new DefaultResponse<Void>("Corpo da requisição inválido"));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<@NonNull DefaultResponse<Void>> handleAccessDenied(AccessDeniedException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(new DefaultResponse<Void>("Acesso negado"));
    }

    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<@NonNull DefaultResponse<Void>> handleGeneric(RuntimeException ex) {
        log.error("Erro inesperado", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(new DefaultResponse<Void>("Erro interno do servidor"));
    }
}