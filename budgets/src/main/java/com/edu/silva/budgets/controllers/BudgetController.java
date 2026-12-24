package com.edu.silva.budgets.controllers;

import com.edu.silva.common.DefaultResponse;
import com.edu.silva.common.PageResponse;
import com.edu.silva.budgets.domain.dtos.requests.NewBudgetRequestDTO;
import com.edu.silva.budgets.domain.dtos.requests.PublicBudgetDecisionRequestDTO;
import com.edu.silva.budgets.domain.dtos.requests.UpdateBudgetRequestDTO;
import com.edu.silva.budgets.domain.dtos.responses.BudgetResponseDTO;
import com.edu.silva.budgets.services.BudgetService;
import jakarta.validation.Valid;
import lombok.NonNull;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
public class BudgetController {

    private final String BASE_URL = "/budgets/budgets";

    private final BudgetService service;

    public BudgetController(BudgetService service) {
        this.service = service;
    }

    @GetMapping("/budgets")
    public ResponseEntity<@NonNull DefaultResponse<PageResponse<BudgetResponseDTO>>> getAll(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String title,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String paymentStatus
    ) {
        Page<@NonNull BudgetResponseDTO> budgets = service.findAll(page, size, title, status, paymentStatus);

        return ResponseEntity.ok(
                DefaultResponse.paged("Find all budgets successfully", budgets, BASE_URL)
        );
    }

    @PostMapping("/budgets")
    public ResponseEntity<@NonNull DefaultResponse<BudgetResponseDTO>> add(
            @RequestBody @Valid NewBudgetRequestDTO dto
    ) {
        BudgetResponseDTO budget = service.save(dto);

        return ResponseEntity.ok(
                new DefaultResponse<>("Budget successfully saved", budget, BASE_URL, budget.getId())
        );
    }

    @GetMapping("/budgets/{id}")
    public ResponseEntity<@NonNull DefaultResponse<BudgetResponseDTO>> get(
            @PathVariable UUID id
    ) {
        BudgetResponseDTO dto = service.findById(id);
        return ResponseEntity.ok(
                new DefaultResponse<>("Budget successfully retrieved", dto, BASE_URL, id)
        );
    }

    @DeleteMapping("/budgets/{id}")
    public ResponseEntity<@NonNull DefaultResponse<Void>> delete(
            @PathVariable UUID id
    ) {
        service.delete(id);
        return ResponseEntity.ok(
                new DefaultResponse<Void>("Budget successfully deleted")
        );
    }

    @PostMapping("/budgets/{id}/payment-link")
    public ResponseEntity<@NonNull DefaultResponse<BudgetResponseDTO>> createPaymentLink(
            @PathVariable UUID id
    ) {
        BudgetResponseDTO dto = service.createPaymentLink(id);
        return ResponseEntity.ok(
                new DefaultResponse<>("Payment link successfully generated", dto, BASE_URL, id)
        );
    }

    @PostMapping("/budgets/{id}/approval-token/regenerate")
    public ResponseEntity<@NonNull DefaultResponse<BudgetResponseDTO>> regenerateApprovalToken(
            @PathVariable UUID id
    ) {
        BudgetResponseDTO dto = service.regenerateApprovalToken(id);
        return ResponseEntity.ok(
                new DefaultResponse<>("Approval token successfully regenerated", dto, BASE_URL, id)
        );
    }

    @PutMapping("/budgets/{id}")
    public ResponseEntity<@NonNull DefaultResponse<BudgetResponseDTO>> update(
            @PathVariable UUID id,
            @RequestBody @Valid UpdateBudgetRequestDTO dto
    ) {
        return ResponseEntity.ok(
                new DefaultResponse<>("Budget successfully saved", service.update(id, dto), BASE_URL, id)
        );
    }

    // --- Link público de aprovação (sem login, autenticado pelo token) ---

    @GetMapping("/budgets/public/{token}")
    public ResponseEntity<@NonNull DefaultResponse<BudgetResponseDTO>> publicGet(
            @PathVariable UUID token
    ) {
        return ResponseEntity.ok(
                new DefaultResponse<>("Budget successfully retrieved", service.findByApprovalToken(token))
        );
    }

    @PostMapping("/budgets/public/{token}/decision")
    public ResponseEntity<@NonNull DefaultResponse<BudgetResponseDTO>> publicDecision(
            @PathVariable UUID token,
            @RequestBody @Valid PublicBudgetDecisionRequestDTO dto
    ) {
        return ResponseEntity.ok(
                new DefaultResponse<>("Budget decision successfully saved",
                        service.decideByApprovalToken(token, dto.status()))
        );
    }
}
