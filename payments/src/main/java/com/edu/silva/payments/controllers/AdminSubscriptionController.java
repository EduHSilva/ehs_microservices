package com.edu.silva.payments.controllers;

import com.edu.silva.payments.domain.dtos.AdminRefundResponse;
import com.edu.silva.payments.domain.dtos.AdminSubscriptionListResponse;
import com.edu.silva.payments.domain.dtos.AdminSubscriptionResponse;
import com.edu.silva.payments.domain.dtos.CancelSubscriptionRequest;
import com.edu.silva.payments.exceptions.PaymentExceptions;
import com.edu.silva.payments.infra.security.RequestIdentity;
import com.edu.silva.payments.services.SubscriptionService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/admin/subscriptions")
public class AdminSubscriptionController {

    private final SubscriptionService subscriptionService;

    public AdminSubscriptionController(SubscriptionService subscriptionService) {
        this.subscriptionService = subscriptionService;
    }

    @GetMapping
    public AdminSubscriptionListResponse list(
            HttpServletRequest request,
            @RequestParam(value = "page", required = false) Integer page,
            @RequestParam(value = "size", required = false) Integer size,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "planCode", required = false) String planCode,
            @RequestParam(value = "cycle", required = false) String cycle,
            @RequestParam(value = "userId", required = false) UUID userId
    ) {
        RequestIdentity.requireAdmin(request);
        return subscriptionService.listAdmin(page, size, status, planCode, cycle, userId);
    }

    @PostMapping("/{id}/cancel")
    public AdminSubscriptionResponse cancel(
            HttpServletRequest request,
            @PathVariable("id") UUID id,
            @RequestBody(required = false) CancelSubscriptionRequest body
    ) {
        RequestIdentity.requireAdmin(request);
        if (body == null || body.atPeriodEnd() == null) {
            throw new PaymentExceptions.BadRequestException("atPeriodEnd é obrigatório");
        }
        return subscriptionService.cancelSubscription(id, body.atPeriodEnd());
    }

    @PostMapping("/{id}/refund")
    public AdminRefundResponse refund(
            HttpServletRequest request,
            @PathVariable("id") UUID id
    ) {
        RequestIdentity.requireAdmin(request);
        return subscriptionService.refundSubscription(id);
    }

    @PostMapping("/{id}/resync")
    public AdminSubscriptionResponse resync(
            HttpServletRequest request,
            @PathVariable("id") UUID id
    ) {
        RequestIdentity.requireAdmin(request);
        return subscriptionService.resyncSubscription(id);
    }
}
