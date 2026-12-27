package com.edu.silva.users.controllers;

import com.edu.silva.common.DefaultResponse;
import com.edu.silva.common.PageResponse;
import com.edu.silva.users.domain.dtos.requests.UpdateUserRequestDTO;
import com.edu.silva.users.domain.dtos.requests.UpdateUserRolesRequestDTO;
import com.edu.silva.users.domain.dtos.requests.UpdateUserStatusRequestDTO;
import com.edu.silva.users.domain.dtos.responses.UserResponseDTO;
import com.edu.silva.users.domain.dtos.responses.UserStatsResponseDTO;
import com.edu.silva.users.domain.enums.UserRole;
import com.edu.silva.users.domain.enums.UserStatus;
import com.edu.silva.users.infra.security.annotattions.OnlyAdmin;
import com.edu.silva.users.services.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.NonNull;
import org.springframework.data.domain.Page;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.UUID;

@Tag(name = "Users", description = "Gestão de usuários e confirmação de conta")
@RestController
@SecurityRequirement(name = "bearerAuth")
public class UserController {
    private final UserService service;

    private final String BASE_URL = "/users";

    public UserController(UserService userService) {
        this.service = userService;
    }
    @Operation(summary = "Lista usuários", description = "Busca paginada somente para ADMIN com filtros opcionais de texto, status, role e ordenação.")
    @GetMapping()
    @OnlyAdmin
    ResponseEntity<@NonNull DefaultResponse<PageResponse<UserResponseDTO>>> all(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) UserStatus status,
            @RequestParam(required = false) UserRole role,
            @RequestParam(defaultValue = "createdDate") String sort,
            @RequestParam(defaultValue = "desc") String direction
    ) {
        Page<@NonNull UserResponseDTO> users = service.search(q, status, role, page, size, sort, direction);
        return ResponseEntity.ok(DefaultResponse.paged("Usuários listados com sucesso", users, BASE_URL));
    }

    @Operation(summary = "Estatísticas de usuários", description = "Contadores de usuários somente para ADMIN agrupados pelo intervalo informado.")
    @GetMapping("/stats")
    @OnlyAdmin
    ResponseEntity<@NonNull DefaultResponse<UserStatsResponseDTO>> stats(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "day") String interval
    ) {
        return ResponseEntity.ok(new DefaultResponse<>("Estatísticas de usuários obtidas com sucesso", service.stats(from, to, interval)));
    }

    @Operation(summary = "Exporta usuários em CSV", description = "Exportação CSV somente para ADMIN com filtros opcionais de texto, status e role.")
    @GetMapping("/export")
    @OnlyAdmin
    ResponseEntity<byte[]> export(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) UserStatus status,
            @RequestParam(required = false) UserRole role
    ) {
        byte[] csv = service.exportCsv(q, status, role).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"usuarios.csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(csv);
    }
    @Operation(summary = "Obtém usuário por id", description = "Retorna o usuário autenticado ou qualquer usuário quando quem chama é ADMIN.")
    @GetMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN') or #id == principal.id")
    ResponseEntity<@NonNull DefaultResponse<UserResponseDTO>> one(@PathVariable UUID id) {
        return ResponseEntity.ok(new DefaultResponse<>("Usuário encontrado com sucesso", service.findById(id), BASE_URL, id));
    }
    @SecurityRequirements
    @Operation(summary = "Confirma conta", description = "Endpoint público de confirmação de conta chamado pela página estática de confirmação.")
    @GetMapping(value = "/confirm/{id}")
    public ResponseEntity<@NonNull DefaultResponse<Void>> confirm(@PathVariable UUID id) {
        service.confirm(id);
        // A página /user/confirm/ (estática) chama este endpoint e mostra o resultado;
        // não devolvemos dados do usuário em uma rota pública.
        return ResponseEntity.ok(new DefaultResponse<>("Conta confirmada com sucesso"));
    }
    @Operation(summary = "Atualiza usuário", description = "Atualiza o usuário autenticado ou qualquer usuário quando quem chama é ADMIN.")
    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN') or #id == principal.id")
    ResponseEntity<@NonNull DefaultResponse<UserResponseDTO>> update(@RequestBody @Valid UpdateUserRequestDTO request, @PathVariable UUID id) {
        return ResponseEntity.ok(new DefaultResponse<>("Usuário atualizado com sucesso", service.update(id, request), BASE_URL, id));
    }
    @Operation(summary = "Atualiza status do usuário", description = "Atualização do status da conta somente para ADMIN.")
    @PatchMapping("/{id}/status")
    @OnlyAdmin
    ResponseEntity<@NonNull DefaultResponse<UserResponseDTO>> updateStatus(@RequestBody @Valid UpdateUserStatusRequestDTO request, @PathVariable UUID id) {
        return ResponseEntity.ok(new DefaultResponse<>("Status do usuário atualizado com sucesso", service.updateStatus(id, request.status()), BASE_URL, id));
    }

    @Operation(summary = "Atualiza roles do usuário", description = "Substituição das roles do usuário somente para ADMIN.")
    @PostMapping("/{id}/roles")
    @OnlyAdmin
    ResponseEntity<@NonNull DefaultResponse<UserResponseDTO>> addRoles(
            @RequestBody @Valid UpdateUserRolesRequestDTO request,
            @PathVariable UUID id
    ) {
        return ResponseEntity.ok(new DefaultResponse<>(
                "Roles do usuário atualizadas com sucesso", service.addRoles(id, request.roles()), BASE_URL, id));
    }

    @Operation(summary = "Reenvia e-mail de confirmação", description = "Reenvio do e-mail de confirmação de conta somente para ADMIN.")
    @PostMapping("/{id}/resend-confirmation")
    @OnlyAdmin
    ResponseEntity<@NonNull DefaultResponse<Void>> resendConfirmation(@PathVariable UUID id) {
        service.resendConfirmation(id);
        return ResponseEntity.ok(new DefaultResponse<>("E-mail de confirmação reenviado com sucesso"));
    }

    @Operation(summary = "Exclui usuário", description = "Remoção de usuário somente para ADMIN.")
    @DeleteMapping("/{id}")
    @OnlyAdmin
    ResponseEntity<@NonNull DefaultResponse<Void>> delete(@PathVariable UUID id) {
        service.delete(id);
        return ResponseEntity.ok(new DefaultResponse<>("Usuário excluído com sucesso"));
    }
}
