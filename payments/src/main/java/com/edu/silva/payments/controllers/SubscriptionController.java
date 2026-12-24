package com.edu.silva.payments.controllers;

import com.edu.silva.payments.domain.dtos.CheckoutRequest;
import com.edu.silva.payments.domain.dtos.CheckoutSessionResponse;
import com.edu.silva.payments.domain.dtos.PlanResponse;
import com.edu.silva.payments.domain.dtos.PortalSessionResponse;
import com.edu.silva.payments.domain.dtos.SubscriptionMeResponse;
import com.edu.silva.payments.infra.security.RequestIdentity;
import com.edu.silva.payments.services.SubscriptionService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
public class SubscriptionController {

    private final SubscriptionService subscriptionService;

    public SubscriptionController(SubscriptionService subscriptionService) {
        this.subscriptionService = subscriptionService;
    }

    @GetMapping("/plans")
    public List<PlanResponse> listPlans(HttpServletRequest request) {
        RequestIdentity.requireUserId(request);
        return subscriptionService.listPlans();
    }

    @PostMapping("/subscriptions/checkout")
    public CheckoutSessionResponse createCheckout(
            HttpServletRequest request,
            @RequestBody(required = false) CheckoutRequest body
    ) {
        UUID userId = RequestIdentity.requireUserId(request);
        return subscriptionService.createCheckout(userId, body);
    }

    @PostMapping("/subscriptions/portal")
    public PortalSessionResponse openPortal(HttpServletRequest request) {
        UUID userId = RequestIdentity.requireUserId(request);
        return subscriptionService.openPortal(userId);
    }

    @GetMapping("/subscriptions/me")
    public SubscriptionMeResponse me(HttpServletRequest request) {
        UUID userId = RequestIdentity.requireUserId(request);
        boolean admin = RequestIdentity.hasAdminRole(request);
        return subscriptionService.getMySubscription(userId, admin);
    }
}
