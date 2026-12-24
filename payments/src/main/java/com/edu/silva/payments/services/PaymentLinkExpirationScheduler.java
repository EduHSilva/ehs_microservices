package com.edu.silva.payments.services;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Component
public class PaymentLinkExpirationScheduler {

    private final PaymentService paymentService;
    private final long linkTtlDays;
    private final Clock clock;

    @Autowired
    public PaymentLinkExpirationScheduler(
            PaymentService paymentService,
            @Value("${payments.link-ttl-days:7}") long linkTtlDays
    ) {
        this(paymentService, linkTtlDays, Clock.systemUTC());
    }

    PaymentLinkExpirationScheduler(PaymentService paymentService, long linkTtlDays, Clock clock) {
        this.paymentService = paymentService;
        this.linkTtlDays = linkTtlDays;
        this.clock = clock;
    }

    @Scheduled(
            fixedDelayString = "${payments.expiration-check-interval-ms:300000}",
            initialDelayString = "${payments.expiration-check-interval-ms:300000}"
    )
    public void expireStaleLinks() {
        if (linkTtlDays <= 0) {
            return;
        }
        Instant cutoff = clock.instant().minus(linkTtlDays, ChronoUnit.DAYS);
        paymentService.expireActiveLinksBefore(cutoff);
    }
}
