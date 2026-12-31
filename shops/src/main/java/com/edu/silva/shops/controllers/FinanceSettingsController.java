package com.edu.silva.shops.controllers;

import com.edu.silva.common.DefaultResponse;
import com.edu.silva.shops.domain.dtos.request.UpdateFinanceSettingsRequest;
import com.edu.silva.shops.domain.dtos.response.ExpenseCategoryOptionDTO;
import com.edu.silva.shops.domain.dtos.response.FinanceAccountOptionDTO;
import com.edu.silva.shops.domain.dtos.response.FinanceSettingsResponseDTO;
import com.edu.silva.shops.services.FinanceSettingsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.NonNull;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "Finance Settings", description = "Integração do Compras com o Finanças")
@RestController
@RequestMapping("/finance-settings")
public class FinanceSettingsController {

    private final FinanceSettingsService service;

    public FinanceSettingsController(FinanceSettingsService service) {
        this.service = service;
    }

    @Operation(summary = "Get finance integration settings")
    @GetMapping
    public ResponseEntity<@NonNull DefaultResponse<FinanceSettingsResponseDTO>> get() {
        return ResponseEntity.ok(new DefaultResponse<>(
                "Finance settings successfully retrieved", service.getSettings()));
    }

    @Operation(summary = "Update finance integration settings")
    @PutMapping
    public ResponseEntity<@NonNull DefaultResponse<FinanceSettingsResponseDTO>> update(
            @RequestBody @Valid UpdateFinanceSettingsRequest request
    ) {
        return ResponseEntity.ok(new DefaultResponse<>(
                "Finance settings successfully saved", service.updateSettings(request)));
    }

    @Operation(summary = "List owned accounts in Finanças")
    @GetMapping("/accounts")
    public ResponseEntity<@NonNull DefaultResponse<List<FinanceAccountOptionDTO>>> listAccounts() {
        return ResponseEntity.ok(new DefaultResponse<>(
                "Finance accounts successfully retrieved", service.listAccounts()));
    }

    @Operation(summary = "List expense categories in Finanças")
    @GetMapping("/categories")
    public ResponseEntity<@NonNull DefaultResponse<List<ExpenseCategoryOptionDTO>>> listCategories() {
        return ResponseEntity.ok(new DefaultResponse<>(
                "Expense categories successfully retrieved", service.listCategories()));
    }
}
