package com.edu.silva.budgets.controllers;

import com.edu.silva.budgets.domain.dtos.requests.InternalPaymentStatusRequestDTO;
import com.edu.silva.budgets.services.BudgetService;
import com.edu.silva.common.DefaultResponse;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.validation.Valid;
import lombok.NonNull;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Hidden
@RestController
@RequestMapping("/internal/budgets")
public class InternalBudgetController {

    private final BudgetService service;

    public InternalBudgetController(BudgetService service) {
        this.service = service;
    }

    @PostMapping("/payment-status")
    public ResponseEntity<@NonNull DefaultResponse<Void>> updatePaymentStatus(
            @RequestBody @Valid InternalPaymentStatusRequestDTO dto
    ) {
        service.updatePaymentStatus(dto);
        return ResponseEntity.ok(new DefaultResponse<>("Payment status updated"));
    }
}
