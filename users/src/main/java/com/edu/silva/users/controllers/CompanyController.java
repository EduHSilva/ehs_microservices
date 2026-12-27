package com.edu.silva.users.controllers;

import com.edu.silva.common.DefaultResponse;
import com.edu.silva.common.PageResponse;
import com.edu.silva.users.domain.dtos.requests.UpdateCompanyRequestDTO;
import com.edu.silva.users.domain.dtos.responses.CompanyResponseDTO;
import com.edu.silva.users.services.CompanyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.NonNull;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

@Tag(name = "Companies", description = "Gestão de empresas")
@RestController()
@SecurityRequirement(name = "bearerAuth")
public class CompanyController {
    private final CompanyService service;

    private final String BASE_URL = "/companies";

    public CompanyController(CompanyService service) {
        this.service = service;
    }

    @Operation(summary = "Lista empresas", description = "Busca paginada com filtros opcionais de texto e ordenação.")
    @GetMapping(BASE_URL)
    ResponseEntity<@NonNull DefaultResponse<PageResponse<CompanyResponseDTO>>> all(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "createdDate") String sort,
            @RequestParam(defaultValue = "desc") String direction
    ) {
        Page<@NonNull CompanyResponseDTO> company = service.search(q, page, size, sort, direction);
        return ResponseEntity.ok(DefaultResponse.paged("Empresas listadas com sucesso", company, BASE_URL));
    }

    @Operation(summary = "Exporta empresas em CSV", description = "Exportação CSV com filtro opcional de texto.")
    @GetMapping(BASE_URL + "/export")
    ResponseEntity<byte[]> export(@RequestParam(required = false) String q) {
        byte[] csv = service.exportCsv(q).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"empresas.csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(csv);
    }
    @Operation(summary = "Obtém empresa por id")
    @GetMapping(BASE_URL + "/{id}")
    ResponseEntity<@NonNull DefaultResponse<CompanyResponseDTO>> one(@PathVariable UUID id) {
        return ResponseEntity.ok(new DefaultResponse<>("Empresa encontrada com sucesso", service.findById(id), BASE_URL, id));
    }
    @Operation(summary = "Atualiza empresa")
    @PutMapping(BASE_URL + "/{id}")
    ResponseEntity<@NonNull DefaultResponse<CompanyResponseDTO>> update(@RequestBody @Valid UpdateCompanyRequestDTO request, @PathVariable UUID id) {
        return ResponseEntity.ok(new DefaultResponse<>("Empresa atualizada com sucesso", service.update(id, request), BASE_URL, id));
    }

    @Operation(summary = "Exclui empresa")
    @DeleteMapping(BASE_URL + "/{id}")
    ResponseEntity<@NonNull DefaultResponse<Void>> delete(@PathVariable UUID id) {
        service.delete(id);
        return ResponseEntity.ok(new DefaultResponse<>("Empresa excluída com sucesso"));
    }
}
