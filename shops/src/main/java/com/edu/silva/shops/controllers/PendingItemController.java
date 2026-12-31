package com.edu.silva.shops.controllers;

import com.edu.silva.common.DefaultResponse;
import com.edu.silva.shops.domain.dtos.request.ConcludePendingItemRequest;
import com.edu.silva.shops.domain.dtos.request.CreatePendingItemRequest;
import com.edu.silva.shops.domain.dtos.request.UpdatePendingQuantityRequest;
import com.edu.silva.shops.domain.dtos.response.PendingItemDTO;
import com.edu.silva.shops.domain.dtos.response.PurchaseItemDTO;
import com.edu.silva.shops.services.PendingItemService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.NonNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@Tag(name = "Pending Items", description = "Lista de compras pendente")
@RestController
@RequestMapping("/pending-items")
public class PendingItemController {

    private final PendingItemService service;

    public PendingItemController(PendingItemService service) {
        this.service = service;
    }

    @Operation(summary = "List pending items")
    @GetMapping
    public ResponseEntity<@NonNull DefaultResponse<List<PendingItemDTO>>> list() {
        return ResponseEntity.ok(new DefaultResponse<>(
                "Pending items successfully retrieved", service.list()));
    }

    @Operation(summary = "Add a pending item")
    @PostMapping
    public ResponseEntity<@NonNull DefaultResponse<PendingItemDTO>> add(
            @RequestBody @Valid CreatePendingItemRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(new DefaultResponse<>(
                "Pending item successfully added", service.add(request)));
    }

    @Operation(summary = "Update pending item quantity")
    @PutMapping("/{id}")
    public ResponseEntity<@NonNull DefaultResponse<PendingItemDTO>> update(
            @PathVariable UUID id,
            @RequestBody @Valid UpdatePendingQuantityRequest request
    ) {
        return ResponseEntity.ok(new DefaultResponse<>(
                "Pending item successfully updated", service.update(id, request)));
    }

    @Operation(summary = "Remove a pending item")
    @DeleteMapping("/{id}")
    public ResponseEntity<@NonNull DefaultResponse<Void>> delete(@PathVariable UUID id) {
        service.delete(id);
        return ResponseEntity.ok(new DefaultResponse<>("Pending item successfully removed"));
    }

    @Operation(summary = "Conclude a pending item into a purchase list")
    @PostMapping("/{id}/conclude")
    public ResponseEntity<@NonNull DefaultResponse<PurchaseItemDTO>> conclude(
            @PathVariable UUID id,
            @RequestBody @Valid ConcludePendingItemRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(new DefaultResponse<>(
                "Pending item successfully concluded", service.conclude(id, request)));
    }
}
