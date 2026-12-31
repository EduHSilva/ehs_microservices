package com.edu.silva.shops.controllers;

import com.edu.silva.common.DefaultResponse;
import com.edu.silva.shops.domain.dtos.response.PriceObservationDTO;
import com.edu.silva.shops.domain.dtos.response.ProductPriceOverviewDTO;
import com.edu.silva.shops.domain.dtos.response.ProductWithLastPriceDTO;
import com.edu.silva.shops.services.ProductService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.NonNull;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@Tag(name = "Products", description = "Catálogo de produtos, preços e histórico")
@RestController
@RequestMapping("/products")
public class ProductController {

    private final ProductService service;

    public ProductController(ProductService service) {
        this.service = service;
    }

    @Operation(summary = "List products with last price")
    @GetMapping
    public ResponseEntity<@NonNull DefaultResponse<List<ProductWithLastPriceDTO>>> list() {
        return ResponseEntity.ok(new DefaultResponse<>(
                "Products successfully retrieved", service.listProducts()));
    }

    @Operation(summary = "List price overview per product")
    @GetMapping("/price-overview")
    public ResponseEntity<@NonNull DefaultResponse<List<ProductPriceOverviewDTO>>> priceOverview(
            @RequestParam(name = "query", required = false) String query
    ) {
        return ResponseEntity.ok(new DefaultResponse<>(
                "Price overview successfully retrieved", service.priceOverview(query)));
    }

    @Operation(summary = "Get product by id")
    @GetMapping("/{id}")
    public ResponseEntity<@NonNull DefaultResponse<ProductWithLastPriceDTO>> get(@PathVariable UUID id) {
        return ResponseEntity.ok(new DefaultResponse<>(
                "Product successfully retrieved", service.getProduct(id)));
    }

    @Operation(summary = "List price history of a product")
    @GetMapping("/{id}/price-history")
    public ResponseEntity<@NonNull DefaultResponse<List<PriceObservationDTO>>> priceHistory(
            @PathVariable UUID id
    ) {
        return ResponseEntity.ok(new DefaultResponse<>(
                "Price history successfully retrieved", service.priceHistory(id)));
    }
}
