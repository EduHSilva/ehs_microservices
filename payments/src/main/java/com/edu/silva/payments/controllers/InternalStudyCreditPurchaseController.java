package com.edu.silva.payments.controllers;

import com.edu.silva.payments.domain.dtos.CreateStudyCreditPurchaseRequest;
import com.edu.silva.payments.domain.dtos.StudyCreditPurchaseResponse;
import com.edu.silva.payments.services.StudyCreditService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/study/credit-purchases")
public class InternalStudyCreditPurchaseController {

    private final StudyCreditService studyCreditService;

    public InternalStudyCreditPurchaseController(StudyCreditService studyCreditService) {
        this.studyCreditService = studyCreditService;
    }

    @PostMapping
    public ResponseEntity<StudyCreditPurchaseResponse> create(
            @Valid @RequestBody CreateStudyCreditPurchaseRequest request
    ) {
        return ResponseEntity.ok(studyCreditService.createPurchase(request));
    }
}
