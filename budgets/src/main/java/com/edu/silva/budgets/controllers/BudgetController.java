package com.edu.silva.budgets.controllers;

import com.edu.silva.common.DefaultResponse;
import com.edu.silva.common.PageResponse;
import com.edu.silva.budgets.domain.dtos.requests.NewBudgetRequestDTO;
import com.edu.silva.budgets.domain.dtos.requests.PublicBudgetDecisionRequestDTO;
import com.edu.silva.budgets.domain.dtos.requests.UpdateBudgetRequestDTO;
import com.edu.silva.budgets.domain.dtos.responses.BudgetResponseDTO;
import com.edu.silva.budgets.services.BudgetService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.NonNull;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@Tag(name = "Budgets", description = "Budgets, public approval links and payment links")
@RestController
public class BudgetController {

    private final String BASE_URL = "/budgets/budgets";

    private final BudgetService service;

    public BudgetController(BudgetService service) {
        this.service = service;
    }

    @Operation(
            summary = "List budgets",
            description = "Lists the authenticated user's budgets with pagination and optional title, "
                    + "budget status and payment status filters."
    )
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

    @Operation(
            summary = "Create budget",
            description = "Creates a budget in DRAFT status with items, validity in days and a public approval token."
    )
    @PostMapping("/budgets")
    public ResponseEntity<@NonNull DefaultResponse<BudgetResponseDTO>> add(
            @RequestBody @Valid NewBudgetRequestDTO dto
    ) {
        BudgetResponseDTO budget = service.save(dto);

        return ResponseEntity.ok(
                new DefaultResponse<>("Budget successfully saved", budget, BASE_URL, budget.getId())
        );
    }

    @Operation(
            summary = "Get budget by id",
            description = "Returns a budget owned by the authenticated user."
    )
    @GetMapping("/budgets/{id}")
    public ResponseEntity<@NonNull DefaultResponse<BudgetResponseDTO>> get(
            @PathVariable UUID id
    ) {
        BudgetResponseDTO dto = service.findById(id);
        return ResponseEntity.ok(
                new DefaultResponse<>("Budget successfully retrieved", dto, BASE_URL, id)
        );
    }

    @Operation(
            summary = "Delete budget",
            description = "Performs a logical delete, marking the budget as DELETED."
    )
    @DeleteMapping("/budgets/{id}")
    public ResponseEntity<@NonNull DefaultResponse<Void>> delete(
            @PathVariable UUID id
    ) {
        service.delete(id);
        return ResponseEntity.ok(
                new DefaultResponse<Void>("Budget successfully deleted")
        );
    }

    @Operation(
            summary = "Generate payment link",
            description = "Creates or reuses a Stripe payment link for an APPROVED or WORKING budget owned by the user. "
                    + "Uses the provider's Stripe Connect account when available; card charges include the estimated "
                    + "Stripe fee in the total."
    )
    @PostMapping("/budgets/{id}/payment-link")
    public ResponseEntity<@NonNull DefaultResponse<BudgetResponseDTO>> createPaymentLink(
            @PathVariable UUID id
    ) {
        BudgetResponseDTO dto = service.createPaymentLink(id);
        return ResponseEntity.ok(
                new DefaultResponse<>("Payment link successfully generated", dto, BASE_URL, id)
        );
    }

    @Operation(
            summary = "Retry finance sync",
            description = "Retries syncing a paid budget's income transaction with Finanças."
    )
    @PostMapping("/budgets/{id}/finance-sync/retry")
    public ResponseEntity<@NonNull DefaultResponse<BudgetResponseDTO>> retryFinanceSync(
            @PathVariable UUID id
    ) {
        BudgetResponseDTO dto = service.retryFinanceSync(id);
        return ResponseEntity.ok(
                new DefaultResponse<>("Finance sync retried", dto, BASE_URL, id)
        );
    }

    @Operation(
            summary = "Regenerate public approval link",
            description = "Generates a new approval token and expiration for the user's budget, invalidating the previous link."
    )
    @PostMapping("/budgets/{id}/approval-token/regenerate")
    public ResponseEntity<@NonNull DefaultResponse<BudgetResponseDTO>> regenerateApprovalToken(
            @PathVariable UUID id
    ) {
        BudgetResponseDTO dto = service.regenerateApprovalToken(id);
        return ResponseEntity.ok(
                new DefaultResponse<>("Approval token successfully regenerated", dto, BASE_URL, id)
        );
    }

    @Operation(
            summary = "Update budget",
            description = "Updates budget data and items, validating status transitions and kanban ordering."
    )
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

    @SecurityRequirements
    @Operation(
            summary = "Read budget by public approval token",
            description = "Public, unauthenticated and rate-limited lookup by approval token. Expired tokens return 410."
    )
    @GetMapping("/budgets/public/{token}")
    public ResponseEntity<@NonNull DefaultResponse<BudgetResponseDTO>> publicGet(
            @PathVariable UUID token
    ) {
        return ResponseEntity.ok(
                new DefaultResponse<>("Budget successfully retrieved", service.findByApprovalToken(token))
        );
    }

    @SecurityRequirements
    @Operation(
            summary = "Record public approval decision",
            description = "Public, unauthenticated and rate-limited approval or denial using the approval token, "
                    + "validating allowed status transitions."
    )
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
