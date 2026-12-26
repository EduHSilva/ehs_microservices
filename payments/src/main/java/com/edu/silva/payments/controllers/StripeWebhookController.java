package com.edu.silva.payments.controllers;

import com.edu.silva.payments.services.PaymentService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.Map;

@RestController
@RequestMapping("/webhooks")
public class StripeWebhookController {

    private static final String SIGNATURE_HEADER = "Stripe-Signature";

    private final PaymentService paymentService;

    public StripeWebhookController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping("/stripe")
    public ResponseEntity<Map<String, Object>> stripeWebhook(
            @RequestBody(required = false) byte[] rawBody,
            @RequestHeader(value = SIGNATURE_HEADER, required = false) String signatureHeader
    ) {
        String payload = rawBody == null ? "" : new String(rawBody, StandardCharsets.UTF_8);
        paymentService.handleWebhook(payload, signatureHeader);
        return ResponseEntity.ok(Map.of("received", true));
    }

    @PostMapping("/stripe/connect")
    public ResponseEntity<Map<String, Object>> stripeConnectWebhook(
            @RequestBody(required = false) byte[] rawBody,
            @RequestHeader(value = SIGNATURE_HEADER, required = false) String signatureHeader
    ) {
        String payload = rawBody == null ? "" : new String(rawBody, StandardCharsets.UTF_8);
        paymentService.handleConnectWebhook(payload, signatureHeader);
        return ResponseEntity.ok(Map.of("received", true));
    }
}
