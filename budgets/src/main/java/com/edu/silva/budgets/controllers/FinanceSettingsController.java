package com.edu.silva.budgets.controllers;

import com.edu.silva.budgets.domain.dtos.requests.CreatePjAccountRequestDTO;
import com.edu.silva.budgets.domain.dtos.requests.UpdateFinanceSettingsRequestDTO;
import com.edu.silva.budgets.domain.dtos.responses.FinanceAccountOptionDTO;
import com.edu.silva.budgets.domain.dtos.responses.FinanceSettingsResponseDTO;
import com.edu.silva.budgets.domain.dtos.responses.IncomeCategoryOptionDTO;
import com.edu.silva.budgets.domain.dtos.responses.PlanLimitExceededResponse;
import com.edu.silva.budgets.services.FinanceSettingsService;
import com.edu.silva.common.DefaultResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.NonNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "Finance Settings", description = "Integração do Orçamentos com o Finanças")
@RestController
@RequestMapping("/finance-settings")
public class FinanceSettingsController {

    private final FinanceSettingsService service;

    public FinanceSettingsController(FinanceSettingsService service) {
        this.service = service;
    }

    @Operation(
            summary = "Get finance integration settings",
            description = "Retorna a configuração de integração do usuário. planActive indica se o plano pago "
                    + "de Orçamentos está ativo; no free a leitura funciona, mas a ativação não."
    )
    @GetMapping
    public ResponseEntity<@NonNull DefaultResponse<FinanceSettingsResponseDTO>> get() {
        return ResponseEntity.ok(new DefaultResponse<>(
                "Finance settings successfully retrieved", service.getSettings()));
    }

    @Operation(
            summary = "Update finance integration settings",
            description = "Ativa ou desativa a sincronização de pagamentos recebidos com o Finanças. "
                    + "Ativar exige plano pago, conta PJ própria e categoria de entrada do Finanças."
    )
    @ApiResponse(
            responseCode = "402",
            description = "Integração disponível apenas no plano pago de Orçamentos",
            content = @Content(schema = @Schema(implementation = PlanLimitExceededResponse.class))
    )
    @PutMapping
    public ResponseEntity<@NonNull DefaultResponse<FinanceSettingsResponseDTO>> update(
            @RequestBody @Valid UpdateFinanceSettingsRequestDTO request
    ) {
        return ResponseEntity.ok(new DefaultResponse<>(
                "Finance settings successfully saved", service.updateSettings(request)));
    }

    @Operation(
            summary = "List owned PJ accounts in Finanças",
            description = "Lista as contas PJ próprias do usuário no Finanças. Requer plano pago de Orçamentos."
    )
    @ApiResponse(
            responseCode = "402",
            description = "Integração disponível apenas no plano pago de Orçamentos",
            content = @Content(schema = @Schema(implementation = PlanLimitExceededResponse.class))
    )
    @GetMapping("/accounts")
    public ResponseEntity<@NonNull DefaultResponse<List<FinanceAccountOptionDTO>>> listAccounts() {
        return ResponseEntity.ok(new DefaultResponse<>(
                "Finance accounts successfully retrieved", service.listPjAccounts()));
    }

    @Operation(
            summary = "Create a PJ account in Finanças",
            description = "Cria uma conta PJ no Finanças e devolve a opção para seleção. Requer plano pago de Orçamentos."
    )
    @ApiResponse(
            responseCode = "402",
            description = "Integração disponível apenas no plano pago de Orçamentos",
            content = @Content(schema = @Schema(implementation = PlanLimitExceededResponse.class))
    )
    @PostMapping("/accounts")
    public ResponseEntity<@NonNull DefaultResponse<FinanceAccountOptionDTO>> createAccount(
            @RequestBody @Valid CreatePjAccountRequestDTO request
    ) {
        FinanceAccountOptionDTO account = service.createPjAccount(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(new DefaultResponse<>(
                "Finance account successfully created", account));
    }

    @Operation(
            summary = "List income categories in Finanças",
            description = "Lista categorias de entrada do Finanças para uso na sincronização. Requer plano pago de Orçamentos."
    )
    @ApiResponse(
            responseCode = "402",
            description = "Integração disponível apenas no plano pago de Orçamentos",
            content = @Content(schema = @Schema(implementation = PlanLimitExceededResponse.class))
    )
    @GetMapping("/categories")
    public ResponseEntity<@NonNull DefaultResponse<List<IncomeCategoryOptionDTO>>> listCategories() {
        return ResponseEntity.ok(new DefaultResponse<>(
                "Income categories successfully retrieved", service.listIncomeCategories()));
    }
}
