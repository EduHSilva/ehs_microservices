package com.edu.silva.users.controllers;

import com.edu.silva.common.DefaultResponse;
import com.edu.silva.common.PageResponse;
import com.edu.silva.users.domain.dtos.requests.NewWorkerRequestDTO;
import com.edu.silva.users.domain.dtos.requests.UpdateWorkerRequestDTO;
import com.edu.silva.users.domain.dtos.responses.WorkerResponseDTO;
import com.edu.silva.users.domain.entities.User;
import com.edu.silva.users.services.WorkerService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.NonNull;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@Tag(name = "Workers", description = "Funcionários, ajudantes e profissionais terceiros")
@RestController
@SecurityRequirement(name = "bearerAuth")
public class WorkerController {

    private final String BASE_URL = "/workers";

    private final WorkerService service;

    public WorkerController(WorkerService workerService) {
        this.service = workerService;
    }

    @Operation(summary = "Lista profissionais", description = "Busca paginada com filtros opcionais de nome e tipo.")
    @GetMapping("/workers")
    public ResponseEntity<@NonNull DefaultResponse<PageResponse<WorkerResponseDTO>>> getAll(
            @AuthenticationPrincipal User principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String name,
            @RequestParam(required = false) String type
    ) {
        Page<@NonNull WorkerResponseDTO> workers = service.findAll(principal.getId(), page, size, name, type);

        return ResponseEntity.ok(
                DefaultResponse.paged("Profissionais listados com sucesso", workers, BASE_URL)
        );
    }

    @Operation(summary = "Cria profissional", description = "Cadastra um funcionário, ajudante ou terceiro para o usuário autenticado.")
    @PostMapping("/workers")
    public ResponseEntity<@NonNull DefaultResponse<WorkerResponseDTO>> add(
            @AuthenticationPrincipal User principal,
            @RequestBody @Valid NewWorkerRequestDTO dto
    ) {
        WorkerResponseDTO worker = service.save(principal.getId(), dto);

        return ResponseEntity.ok(
                new DefaultResponse<>("Profissional salvo com sucesso", worker, BASE_URL, worker.getId())
        );
    }

    @Operation(summary = "Obtém profissional por id")
    @GetMapping("/workers/{id}")
    public ResponseEntity<@NonNull DefaultResponse<WorkerResponseDTO>> get(
            @AuthenticationPrincipal User principal,
            @PathVariable UUID id
    ) {
        WorkerResponseDTO dto = service.findById(principal.getId(), id);
        return ResponseEntity.ok(
                new DefaultResponse<>("Profissional encontrado com sucesso", dto, BASE_URL, id)
        );
    }

    @Operation(summary = "Exclui profissional")
    @DeleteMapping("/workers/{id}")
    public ResponseEntity<@NonNull DefaultResponse<Void>> delete(
            @AuthenticationPrincipal User principal,
            @PathVariable UUID id
    ) {
        service.delete(principal.getId(), id);
        return ResponseEntity.ok(
                new DefaultResponse<Void>("Profissional excluído com sucesso")
        );
    }

    @Operation(summary = "Atualiza profissional")
    @PutMapping("/workers/{id}")
    public ResponseEntity<@NonNull DefaultResponse<WorkerResponseDTO>> update(
            @AuthenticationPrincipal User principal,
            @PathVariable UUID id,
            @RequestBody @Valid UpdateWorkerRequestDTO dto
    ) {
        return ResponseEntity.ok(
                new DefaultResponse<>("Profissional atualizado com sucesso", service.update(principal.getId(), id, dto), BASE_URL, id)
        );
    }
}
