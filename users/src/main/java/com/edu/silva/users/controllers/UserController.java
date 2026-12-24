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

@Tag(name = "Users", description = "User management and account confirmation")
@RestController
@SecurityRequirement(name = "bearerAuth")
public class UserController {
    private final UserService service;

    private final String BASE_URL = "/users";

    public UserController(UserService userService) {
        this.service = userService;
    }
    @Operation(summary = "List users", description = "Admin-only paginated search with optional text, status, role and sort filters.")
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
        return ResponseEntity.ok(DefaultResponse.paged("Find all users successfully", users, BASE_URL));
    }

    @Operation(summary = "User statistics", description = "Admin-only user counters grouped by the requested interval.")
    @GetMapping("/stats")
    @OnlyAdmin
    ResponseEntity<@NonNull DefaultResponse<UserStatsResponseDTO>> stats(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "day") String interval
    ) {
        return ResponseEntity.ok(new DefaultResponse<>("User statistics successfully retrieved", service.stats(from, to, interval)));
    }

    @Operation(summary = "Export users CSV", description = "Admin-only CSV export with optional text, status and role filters.")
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
    @Operation(summary = "Get user by id", description = "Returns the authenticated user or any user when the caller is an admin.")
    @GetMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN') or #id == principal.id")
    ResponseEntity<@NonNull DefaultResponse<UserResponseDTO>> one(@PathVariable UUID id) {
        return ResponseEntity.ok(new DefaultResponse<>("User find successfully", service.findById(id), BASE_URL, id));
    }
    @SecurityRequirements
    @Operation(summary = "Confirm account", description = "Public account confirmation endpoint called by the static confirmation page.")
    @GetMapping(value = "/confirm/{id}")
    public ResponseEntity<@NonNull DefaultResponse<Void>> confirm(@PathVariable UUID id) {
        service.confirm(id);
        // A página /user/confirm/ (estática) chama este endpoint e mostra o resultado;
        // não devolvemos dados do usuário em uma rota pública.
        return ResponseEntity.ok(new DefaultResponse<>("Conta confirmada com sucesso"));
    }
    @Operation(summary = "Update user", description = "Updates the authenticated user or any user when the caller is an admin.")
    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN') or #id == principal.id")
    ResponseEntity<@NonNull DefaultResponse<UserResponseDTO>> update(@RequestBody @Valid UpdateUserRequestDTO request, @PathVariable UUID id) {
        return ResponseEntity.ok(new DefaultResponse<>("User successfully updated", service.update(id, request), BASE_URL, id));
    }
    @Operation(summary = "Update user status", description = "Admin-only update of the user account status.")
    @PatchMapping("/{id}/status")
    @OnlyAdmin
    ResponseEntity<@NonNull DefaultResponse<UserResponseDTO>> updateStatus(@RequestBody @Valid UpdateUserStatusRequestDTO request, @PathVariable UUID id) {
        return ResponseEntity.ok(new DefaultResponse<>("User status successfully updated", service.updateStatus(id, request.status()), BASE_URL, id));
    }

    @Operation(summary = "Update user roles", description = "Admin-only replacement of the user roles.")
    @PostMapping("/{id}/roles")
    @OnlyAdmin
    ResponseEntity<@NonNull DefaultResponse<UserResponseDTO>> addRoles(
            @RequestBody @Valid UpdateUserRolesRequestDTO request,
            @PathVariable UUID id
    ) {
        return ResponseEntity.ok(new DefaultResponse<>(
                "User roles successfully updated", service.addRoles(id, request.roles()), BASE_URL, id));
    }

    @Operation(summary = "Resend confirmation email", description = "Admin-only resend of the account confirmation email.")
    @PostMapping("/{id}/resend-confirmation")
    @OnlyAdmin
    ResponseEntity<@NonNull DefaultResponse<Void>> resendConfirmation(@PathVariable UUID id) {
        service.resendConfirmation(id);
        return ResponseEntity.ok(new DefaultResponse<>("Confirmation email successfully resent"));
    }

    @Operation(summary = "Delete user", description = "Admin-only user removal.")
    @DeleteMapping("/{id}")
    @OnlyAdmin
    ResponseEntity<@NonNull DefaultResponse<Void>> delete(@PathVariable UUID id) {
        service.delete(id);
        return ResponseEntity.ok(new DefaultResponse<>("User successfully deleted"));
    }
}
