package com.silva.edu.finances.controllers;

import com.edu.silva.common.DefaultResponse;
import com.silva.edu.finances.domain.dtos.response.AssistantSnapshotResponse;
import com.silva.edu.finances.domain.dtos.response.AssistantTransactionsResponse;
import com.silva.edu.finances.domain.dtos.response.DashboardReportResponse;
import com.silva.edu.finances.services.AssistantContextService;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;

/**
 * Contexto somente leitura consumido pelo serviço {@code assistant}. A rota não
 * é exposta pelo gateway (o roteamento externo começa em {@code /finances}); o
 * acesso exige {@code X-Internal-Token} e o usuário vem de {@code X-User-ID},
 * injetado pelo gateway e exigido pelo {@code HibernateUserFilter}.
 */
@Hidden
@RestController
@RequestMapping("/internal/assistant")
@Validated
public class InternalAssistantController {

    private static final String INTERNAL_TOKEN_HEADER = "X-Internal-Token";

    private final AssistantContextService service;

    @Value("${finances.internal-token:}")
    private String internalToken;

    public InternalAssistantController(AssistantContextService service) {
        this.service = service;
    }

    @GetMapping("/snapshot")
    public ResponseEntity<DefaultResponse<AssistantSnapshotResponse>> snapshot(
            @RequestParam @NotBlank String accountId,
            @RequestParam(required = false) String month,
            @RequestHeader(INTERNAL_TOKEN_HEADER) String token) {
        requireInternalToken(token);
        return ResponseEntity.ok(new DefaultResponse<>(
                "Assistant snapshot retrieved", service.snapshot(accountId, month)));
    }

    @GetMapping("/transactions")
    public ResponseEntity<DefaultResponse<AssistantTransactionsResponse>> transactions(
            @RequestParam @NotBlank String accountId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String category,
            @RequestParam(defaultValue = "40") @Min(1) @Max(100) int limit,
            @RequestHeader(INTERNAL_TOKEN_HEADER) String token) {
        requireInternalToken(token);
        return ResponseEntity.ok(new DefaultResponse<>(
                "Assistant transactions retrieved", service.transactions(accountId, from, to, category, limit)));
    }

    @GetMapping("/reports")
    public ResponseEntity<DefaultResponse<DashboardReportResponse>> reports(
            @RequestParam @NotBlank String accountId,
            @RequestParam(defaultValue = "6") @Min(3) @Max(12) int months,
            @RequestHeader(INTERNAL_TOKEN_HEADER) String token) {
        requireInternalToken(token);
        return ResponseEntity.ok(new DefaultResponse<>(
                "Assistant reports retrieved", service.reports(accountId, months)));
    }

    private void requireInternalToken(String token) {
        if (internalToken == null || internalToken.isBlank() || token == null
                || !MessageDigest.isEqual(
                        internalToken.getBytes(StandardCharsets.UTF_8),
                        token.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Invalid internal token");
        }
    }
}
