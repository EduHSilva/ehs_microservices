package com.edu.silva.payments.controllers;

import com.edu.silva.payments.domain.dtos.CreatePaymentLinkRequest;
import com.edu.silva.payments.domain.dtos.PaymentLinkResponse;
import com.edu.silva.payments.services.PaymentService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/internal/payment-links")
public class InternalPaymentLinkController {

    private final PaymentService paymentService;

    public InternalPaymentLinkController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping
    public ResponseEntity<PaymentLinkResponse> create(
            @Valid @RequestBody CreatePaymentLinkRequest request
    ) {
        return ResponseEntity.ok(paymentService.createPaymentLink(request));
    }

    @GetMapping
    public ResponseEntity<PaymentLinkResponse> getCurrent(
            @RequestParam UUID budgetId,
            @RequestParam UUID userId
    ) {
        return ResponseEntity.ok(paymentService.getCurrentPaymentLink(budgetId, userId));
    }
}
