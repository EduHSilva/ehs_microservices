package com.edu.silva.payments.controllers;

import com.edu.silva.payments.domain.dtos.EntitlementsResponse;
import com.edu.silva.payments.services.EntitlementService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Rota interna de entitlements (consumida pelos apps via {@code X-Internal-Token},
 * protegida por {@code InternalTokenFilter}; o gateway nunca expõe {@code /internal}).
 */
@RestController
@RequestMapping("/internal")
public class InternalEntitlementsController {

    private final EntitlementService entitlementService;

    public InternalEntitlementsController(EntitlementService entitlementService) {
        this.entitlementService = entitlementService;
    }

    @GetMapping("/entitlements")
    public EntitlementsResponse entitlements(@RequestParam("userId") UUID userId) {
        return entitlementService.getEntitlements(userId);
    }
}
