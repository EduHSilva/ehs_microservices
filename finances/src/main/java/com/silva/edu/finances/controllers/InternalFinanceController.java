package com.silva.edu.finances.controllers;

import com.edu.silva.common.DefaultResponse;
import com.silva.edu.finances.domain.dtos.request.InternalCreatePjAccountRequest;
import com.silva.edu.finances.domain.dtos.request.InternalExpenseTransactionRequest;
import com.silva.edu.finances.domain.dtos.request.InternalIncomeTransactionRequest;
import com.silva.edu.finances.domain.dtos.response.CategoryResponseDTO;
import com.silva.edu.finances.domain.dtos.response.InternalDeleteTransactionResponse;
import com.silva.edu.finances.domain.dtos.response.InternalExpenseTransactionResponse;
import com.silva.edu.finances.domain.dtos.response.InternalFinanceAccountResponse;
import com.silva.edu.finances.domain.dtos.response.InternalIncomeTransactionResponse;
import com.silva.edu.finances.services.FinanceIntegrationService;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

/**
 * Rotas serviço-a-serviço para a integração de Orçamentos com Finanças. Não são
 * expostas pelo gateway; exigem {@code X-Internal-Token} e o usuário vem de
 * {@code X-User-ID}, exigido pelo {@code HibernateUserFilter}.
 */
@Hidden
@RestController
@RequestMapping("/internal/finance")
public class InternalFinanceController {

    private static final String INTERNAL_TOKEN_HEADER = "X-Internal-Token";

    private final FinanceIntegrationService service;

    @Value("${finances.internal-token:}")
    private String internalToken;

    public InternalFinanceController(FinanceIntegrationService service) {
        this.service = service;
    }

    @GetMapping("/accounts")
    public ResponseEntity<DefaultResponse<List<InternalFinanceAccountResponse>>> accounts(
            @RequestHeader(value = INTERNAL_TOKEN_HEADER, required = false) String token) {
        requireInternalToken(token);
        return ResponseEntity.ok(new DefaultResponse<>(
                "Owned finance accounts retrieved", service.listOwnedAccounts()));
    }

    @PostMapping("/accounts")
    public ResponseEntity<DefaultResponse<InternalFinanceAccountResponse>> createPjAccount(
            @RequestBody @Valid InternalCreatePjAccountRequest request,
            @RequestHeader(value = INTERNAL_TOKEN_HEADER, required = false) String token) {
        requireInternalToken(token);
        return ResponseEntity.status(HttpStatus.CREATED).body(new DefaultResponse<>(
                "PJ account created successfully", service.createPjAccount(request.name())));
    }

    @GetMapping("/income-categories")
    public ResponseEntity<DefaultResponse<List<CategoryResponseDTO>>> incomeCategories(
            @RequestHeader(value = INTERNAL_TOKEN_HEADER, required = false) String token) {
        requireInternalToken(token);
        return ResponseEntity.ok(new DefaultResponse<>(
                "Income categories retrieved", service.listIncomeCategories()));
    }

    @PostMapping("/transactions/income")
    public ResponseEntity<DefaultResponse<InternalIncomeTransactionResponse>> createIncome(
            @RequestBody @Valid InternalIncomeTransactionRequest request,
            @RequestHeader(value = INTERNAL_TOKEN_HEADER, required = false) String token) {
        requireInternalToken(token);
        return ResponseEntity.ok(new DefaultResponse<>(
                "Income transaction processed", service.createIncome(request)));
    }

    @GetMapping("/expense-categories")
    public ResponseEntity<DefaultResponse<List<CategoryResponseDTO>>> expenseCategories(
            @RequestHeader(value = INTERNAL_TOKEN_HEADER, required = false) String token) {
        requireInternalToken(token);
        return ResponseEntity.ok(new DefaultResponse<>(
                "Expense categories retrieved", service.listExpenseCategories()));
    }

    @PostMapping("/transactions/expense")
    public ResponseEntity<DefaultResponse<InternalExpenseTransactionResponse>> createExpense(
            @RequestBody @Valid InternalExpenseTransactionRequest request,
            @RequestHeader(value = INTERNAL_TOKEN_HEADER, required = false) String token) {
        requireInternalToken(token);
        return ResponseEntity.ok(new DefaultResponse<>(
                "Expense transaction processed", service.createExpense(request)));
    }

    @DeleteMapping("/transactions/expense")
    public ResponseEntity<DefaultResponse<InternalDeleteTransactionResponse>> deleteExpense(
            @RequestParam String accountId,
            @RequestParam String importKey,
            @RequestHeader(value = INTERNAL_TOKEN_HEADER, required = false) String token) {
        requireInternalToken(token);
        return ResponseEntity.ok(new DefaultResponse<>(
                "Expense transaction processed", service.deleteExpense(accountId, importKey)));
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
