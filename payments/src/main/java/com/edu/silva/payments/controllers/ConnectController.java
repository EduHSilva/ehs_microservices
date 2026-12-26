package com.edu.silva.payments.controllers;

import com.edu.silva.payments.domain.dtos.ConnectAccountResponse;
import com.edu.silva.payments.domain.dtos.ConnectLinkResponse;
import com.edu.silva.payments.infra.security.RequestIdentity;
import com.edu.silva.payments.services.ConnectService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/connect")
public class ConnectController {

    private final ConnectService connectService;

    public ConnectController(ConnectService connectService) {
        this.connectService = connectService;
    }

    @GetMapping("/account")
    public ConnectAccountResponse account(HttpServletRequest request) {
        UUID userId = RequestIdentity.requireUserId(request);
        return connectService.getStatus(userId);
    }

    @PostMapping("/onboarding")
    public ConnectLinkResponse onboarding(HttpServletRequest request) {
        UUID userId = RequestIdentity.requireUserId(request);
        return new ConnectLinkResponse(connectService.startOnboarding(userId));
    }

    @PostMapping("/dashboard")
    public ConnectLinkResponse dashboard(HttpServletRequest request) {
        UUID userId = RequestIdentity.requireUserId(request);
        return new ConnectLinkResponse(connectService.startDashboard(userId));
    }
}
