package com.edu.silva.shops.controllers;

import com.edu.silva.common.DefaultResponse;
import com.edu.silva.shops.domain.dtos.request.UpdatePurchaseItemRequest;
import com.edu.silva.shops.domain.dtos.request.UpdatePurchaseListRequest;
import com.edu.silva.shops.domain.dtos.response.PurchaseItemDTO;
import com.edu.silva.shops.domain.dtos.response.PurchaseListDTO;
import com.edu.silva.shops.services.PurchaseListService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.NonNull;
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

@Tag(name = "Purchase Lists", description = "Compras concluídas, itens e sincronização com o Finanças")
@RestController
@RequestMapping("/purchase-lists")
public class PurchaseListController {

    private final PurchaseListService service;

    public PurchaseListController(PurchaseListService service) {
        this.service = service;
    }

    @Operation(summary = "List purchase lists with item count and total")
    @GetMapping
    public ResponseEntity<@NonNull DefaultResponse<List<PurchaseListDTO>>> list() {
        return ResponseEntity.ok(new DefaultResponse<>(
                "Purchase lists successfully retrieved", service.list()));
    }

    @Operation(summary = "Get a purchase list")
    @GetMapping("/{id}")
    public ResponseEntity<@NonNull DefaultResponse<PurchaseListDTO>> get(@PathVariable UUID id) {
        return ResponseEntity.ok(new DefaultResponse<>(
                "Purchase list successfully retrieved", service.get(id)));
    }

    @Operation(summary = "Update a purchase list")
    @PutMapping("/{id}")
    public ResponseEntity<@NonNull DefaultResponse<PurchaseListDTO>> update(
            @PathVariable UUID id,
            @RequestBody @Valid UpdatePurchaseListRequest request
    ) {
        return ResponseEntity.ok(new DefaultResponse<>(
                "Purchase list successfully updated", service.update(id, request)));
    }

    @Operation(summary = "Remove a purchase list and its Finanças expense")
    @DeleteMapping("/{id}")
    public ResponseEntity<@NonNull DefaultResponse<Void>> delete(@PathVariable UUID id) {
        service.delete(id);
        return ResponseEntity.ok(new DefaultResponse<>("Purchase list successfully removed"));
    }

    @Operation(summary = "List items of a purchase list")
    @GetMapping("/{id}/items")
    public ResponseEntity<@NonNull DefaultResponse<List<PurchaseItemDTO>>> items(@PathVariable UUID id) {
        return ResponseEntity.ok(new DefaultResponse<>(
                "Purchase items successfully retrieved", service.listItems(id)));
    }

    @Operation(summary = "Update a purchase item")
    @PutMapping("/{listId}/items/{itemId}")
    public ResponseEntity<@NonNull DefaultResponse<PurchaseItemDTO>> updateItem(
            @PathVariable UUID listId,
            @PathVariable UUID itemId,
            @RequestBody @Valid UpdatePurchaseItemRequest request
    ) {
        return ResponseEntity.ok(new DefaultResponse<>(
                "Purchase item successfully updated", service.updateItem(listId, itemId, request)));
    }

    @Operation(summary = "Remove a purchase item")
    @DeleteMapping("/{listId}/items/{itemId}")
    public ResponseEntity<@NonNull DefaultResponse<Void>> deleteItem(
            @PathVariable UUID listId,
            @PathVariable UUID itemId
    ) {
        service.deleteItem(listId, itemId);
        return ResponseEntity.ok(new DefaultResponse<>("Purchase item successfully removed"));
    }

    @Operation(summary = "Retry Finanças expense synchronization for a purchase list")
    @PostMapping("/{id}/finance-sync/retry")
    public ResponseEntity<@NonNull DefaultResponse<PurchaseListDTO>> retryFinanceSync(
            @PathVariable UUID id
    ) {
        return ResponseEntity.ok(new DefaultResponse<>(
                "Finance synchronization processed", service.retryFinanceSync(id)));
    }
}
