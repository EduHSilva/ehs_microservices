package com.silva.edu.finances.controllers;

import com.silva.edu.finances.domain.DashboardHorizon;
import com.silva.edu.finances.domain.dtos.response.DashboardPendingResponse;
import com.silva.edu.finances.domain.dtos.response.DashboardReportResponse;
import com.silva.edu.finances.domain.dtos.response.DashboardSummaryResponse;
import com.silva.edu.finances.domain.dtos.response.InvestmentSummaryResponse;
import com.silva.edu.finances.infra.exceptions.CustomExceptions;
import com.silva.edu.finances.infra.exceptions.GlobalExceptionsHandler;
import com.silva.edu.finances.services.DashboardService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.client.RestTestClient;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DashboardControllerTest {

    @Mock
    private DashboardService service;

    private RestTestClient client;

    @BeforeEach
    void setUp() {
        client = RestTestClient.bindToController(new DashboardController(service))
                .configureServer(builder -> builder.setControllerAdvice(new GlobalExceptionsHandler()))
                .build();
    }

    private DashboardSummaryResponse summaryResponse(int horizon) {
        return new DashboardSummaryResponse("ACC-1", horizon, Instant.parse("2026-11-10T12:00:00Z"),
                new DashboardSummaryResponse.Cash(BigDecimal.TEN, BigDecimal.ONE, BigDecimal.ONE,
                        BigDecimal.ZERO, BigDecimal.TEN),
                new DashboardSummaryResponse.Investments(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                        BigDecimal.ZERO, BigDecimal.ZERO),
                new DashboardSummaryResponse.NetWorth(BigDecimal.TEN, BigDecimal.TEN),
                new DashboardSummaryResponse.LivingCost(null, 0, BigDecimal.ZERO,
                        new DashboardSummaryResponse.Reserve("goal-1", "Reserva", BigDecimal.ZERO, BigDecimal.ZERO)),
                List.of(),
                new DashboardSummaryResponse.Cards(BigDecimal.ZERO, List.of()));
    }

    private DashboardReportResponse reportResponse(int months) {
        return new DashboardReportResponse("ACC-1", months, Instant.parse("2026-11-10T12:00:00Z"),
                "2026-06", "2026-11",
                new DashboardReportResponse.Totals(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                        BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO),
                List.of(), List.of());
    }

    @Test
    void pendingUsesDefaultHorizon() {
        when(service.pending("ACC-1", 30)).thenReturn(new DashboardPendingResponse("ACC-1", 30,
                List.of(new DashboardPendingResponse.Item(java.util.UUID.randomUUID(), "TRANSACTION", "Conta",
                        BigDecimal.TEN, false, LocalDate.of(2026, 11, 10), "PENDING"))));

        client.get().uri("/dashboard/pending?accountId=ACC-1")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Pending items found successfully")
                .jsonPath("$.data.horizonDays").isEqualTo(30)
                .jsonPath("$.data.items[0].kind").isEqualTo("TRANSACTION");

        verify(service).pending("ACC-1", 30);
    }

    @Test
    void pendingUsesMonthHorizon() {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        YearMonth month = YearMonth.from(today).plusMonths(1);
        int expectedHorizon = DashboardHorizon.daysUntilEndOfMonth(month.toString(), today);
        when(service.pending("ACC-1", expectedHorizon))
                .thenReturn(new DashboardPendingResponse("ACC-1", expectedHorizon, List.of()));

        client.get().uri("/dashboard/pending?accountId=ACC-1&month=" + month)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.data.horizonDays").isEqualTo(expectedHorizon);

        verify(service).pending("ACC-1", expectedHorizon);
    }

    @Test
    void pendingRejectsPastMonth() {
        YearMonth past = YearMonth.now(ZoneOffset.UTC).minusMonths(1);

        client.get().uri("/dashboard/pending?accountId=ACC-1&month=" + past)
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Invalid request");
    }

    @Test
    void pendingReturnsForbiddenWhenAccountIsNotAccessible() {
        when(service.pending("ACC-1", 30)).thenThrow(new CustomExceptions.ForbiddenException("Forbidden account"));

        client.get().uri("/dashboard/pending?accountId=ACC-1")
                .exchange()
                .expectStatus().isForbidden()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Forbidden account");
    }

    @Test
    void investmentsDelegatesToService() {
        when(service.investments("ACC-1")).thenReturn(new InvestmentSummaryResponse("ACC-1",
                BigDecimal.valueOf(100), BigDecimal.valueOf(20), BigDecimal.valueOf(80), "BRL"));

        client.get().uri("/dashboard/investments?accountId=ACC-1")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Investment summary found successfully")
                .jsonPath("$.data.balance").isEqualTo(80)
                .jsonPath("$.data.currency").isEqualTo("BRL");

        verify(service).investments("ACC-1");
    }

    @Test
    void summaryUsesDefaultHorizon() {
        when(service.summary("ACC-1", 90)).thenReturn(summaryResponse(90));

        client.get().uri("/dashboard/summary?accountId=ACC-1")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Dashboard summary calculated")
                .jsonPath("$.data.horizonDays").isEqualTo(90)
                .jsonPath("$.data.netWorth.current").isEqualTo(10);

        verify(service).summary("ACC-1", 90);
    }

    @Test
    void summaryUsesExplicitDaysAndMonthHorizon() {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        YearMonth month = YearMonth.from(today).plusMonths(2);
        int expectedHorizon = DashboardHorizon.daysUntilEndOfMonth(month.toString(), today);
        when(service.summary("ACC-1", 45)).thenReturn(summaryResponse(45));
        when(service.summary("ACC-1", expectedHorizon)).thenReturn(summaryResponse(expectedHorizon));

        client.get().uri("/dashboard/summary?accountId=ACC-1&days=45")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.data.horizonDays").isEqualTo(45);

        client.get().uri("/dashboard/summary?accountId=ACC-1&month=" + month)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.data.horizonDays").isEqualTo(expectedHorizon);

        verify(service).summary("ACC-1", 45);
        verify(service).summary("ACC-1", expectedHorizon);
    }

    @Test
    void reportsUseDefaultAndExplicitMonths() {
        when(service.reports("ACC-1", 6)).thenReturn(reportResponse(6));
        when(service.reports("ACC-1", 12)).thenReturn(reportResponse(12));

        client.get().uri("/dashboard/reports?accountId=ACC-1")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Dashboard reports calculated")
                .jsonPath("$.data.months").isEqualTo(6);

        client.get().uri("/dashboard/reports?accountId=ACC-1&months=12")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.data.months").isEqualTo(12);

        verify(service).reports("ACC-1", 6);
        verify(service).reports("ACC-1", 12);
    }

    @Test
    void rejectsMissingAccountId() {
        client.get().uri("/dashboard/summary")
                .exchange()
                .expectStatus().isBadRequest();

        verify(service, org.mockito.Mockito.never()).summary(anyString(), anyInt());
    }
}
