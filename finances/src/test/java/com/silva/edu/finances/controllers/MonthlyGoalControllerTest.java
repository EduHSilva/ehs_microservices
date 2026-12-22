package com.silva.edu.finances.controllers;

import com.silva.edu.finances.domain.dtos.request.GoalContributionRequest;
import com.silva.edu.finances.domain.dtos.request.MonthlyGoalRequest;
import com.silva.edu.finances.domain.dtos.response.MonthlyGoalResponse;
import com.silva.edu.finances.domain.dtos.response.MonthlyGoalSummaryResponse;
import com.silva.edu.finances.domain.enums.GoalMode;
import com.silva.edu.finances.infra.exceptions.CustomExceptions;
import com.silva.edu.finances.infra.exceptions.GlobalExceptionsHandler;
import com.silva.edu.finances.services.MonthlyGoalService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.validation.beanvalidation.MethodValidationInterceptor;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MonthlyGoalControllerTest {

    @Mock
    private MonthlyGoalService service;

    private RestTestClient client;

    @BeforeEach
    void setUp() {
        ProxyFactory factory = new ProxyFactory(new MonthlyGoalController(service));
        factory.setProxyTargetClass(true);
        factory.addAdvice(new MethodValidationInterceptor());
        client = RestTestClient.bindToController((MonthlyGoalController) factory.getProxy())
                .configureServer(builder -> builder.setControllerAdvice(new GlobalExceptionsHandler()))
                .build();
    }

    private MonthlyGoalResponse response(UUID id) {
        return new MonthlyGoalResponse(id, "ACC-1", "Reserva", GoalMode.FIXED, BigDecimal.valueOf(1000),
                BigDecimal.ZERO, BigDecimal.valueOf(5000), "2026-11", true, false, true);
    }

    @Test
    void listsGoals() {
        UUID id = UUID.randomUUID();
        when(service.list("ACC-1", 0, 50)).thenReturn(new PageImpl<>(List.of(response(id)),
                PageRequest.of(0, 50), 1));

        client.get().uri("/goals?accountId=ACC-1")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Goals found successfully")
                .jsonPath("$.data.items[0].title").isEqualTo("Reserva")
                .jsonPath("$.links.self").isEqualTo("/goals?page=0&size=50");
    }

    @Test
    void createsGoal() {
        UUID id = UUID.randomUUID();
        when(service.create(any(MonthlyGoalRequest.class))).thenReturn(response(id));

        client.post().uri("/goals")
                .contentType(MediaType.APPLICATION_JSON)
                .body(validGoalBody())
                .exchange()
                .expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Goal created successfully")
                .jsonPath("$.data.id").isEqualTo(id.toString());

        ArgumentCaptor<MonthlyGoalRequest> captor = ArgumentCaptor.forClass(MonthlyGoalRequest.class);
        verify(service).create(captor.capture());
        assertThat(captor.getValue().mode()).isEqualTo(GoalMode.FIXED);
        assertThat(captor.getValue().amount()).isEqualByComparingTo(BigDecimal.valueOf(1000));
        assertThat(captor.getValue().periodMonth()).isEqualTo("2026-11");
        assertThat(captor.getValue().reserve()).isTrue();
    }

    @Test
    void rejectsInvalidGoalPayload() {
        client.post().uri("/goals")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"title":"Reserva","accountId":"ACC-1","mode":"FIXED","amount":0,"periodMonth":"2026-13"}
                        """)
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Invalid request");

        verify(service, never()).create(any());
    }

    @Test
    void updatesGoal() {
        UUID id = UUID.randomUUID();
        when(service.update(eq(id), any(MonthlyGoalRequest.class))).thenReturn(response(id));

        client.put().uri("/goals/{id}", id)
                .contentType(MediaType.APPLICATION_JSON)
                .body(validGoalBody())
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Goal updated successfully");

        verify(service).update(eq(id), any(MonthlyGoalRequest.class));
    }

    @Test
    void deletesGoal() {
        UUID id = UUID.randomUUID();

        client.delete().uri("/goals/{id}", id)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Goal deleted successfully");

        verify(service).delete(id);
    }

    @Test
    void returnsGoalSummary() {
        UUID id = UUID.randomUUID();
        when(service.summary(id, "2026-11")).thenReturn(new MonthlyGoalSummaryResponse(id, "ACC-1", "Reserva",
                "2026-11", BigDecimal.ZERO, BigDecimal.valueOf(1000), BigDecimal.ZERO, BigDecimal.valueOf(-1000),
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.valueOf(5000), BigDecimal.ZERO, BigDecimal.ZERO));

        client.get().uri("/goals/{id}/summary?periodMonth=2026-11", id)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Goal summary found successfully")
                .jsonPath("$.data.goalId").isEqualTo(id.toString())
                .jsonPath("$.data.periodMonth").isEqualTo("2026-11");
    }

    @Test
    void rejectsInvalidPeriodMonth() {
        UUID id = UUID.randomUUID();

        client.get().uri("/goals/{id}/summary?periodMonth=2026-13", id)
                .exchange()
                .expectStatus().isBadRequest();
    }

    @Test
    void returnsNotFoundWhenGoalIsOutOfScope() {
        UUID id = UUID.randomUUID();
        when(service.summary(id, "2026-11")).thenThrow(new CustomExceptions.EntityNotFoundException("MonthlyGoal", id));

        client.get().uri("/goals/{id}/summary?periodMonth=2026-11", id)
                .exchange()
                .expectStatus().isNotFound()
                .expectBody()
                .jsonPath("$.message").isEqualTo("MonthlyGoal não encontrado: " + id);
    }

    @Test
    void contributesToGoal() {
        UUID id = UUID.randomUUID();

        client.post().uri("/goals/{id}/contributions", id)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"amount":150.00,"date":"2026-11-10","adjustment":false}
                        """)
                .exchange()
                .expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Contribution registered successfully");

        ArgumentCaptor<GoalContributionRequest> captor = ArgumentCaptor.forClass(GoalContributionRequest.class);
        verify(service).contribute(eq(id), captor.capture());
        assertThat(captor.getValue().amount()).isEqualByComparingTo(BigDecimal.valueOf(150));
        assertThat(captor.getValue().date()).isEqualTo(java.time.LocalDate.of(2026, 11, 10));
        assertThat(captor.getValue().adjustment()).isFalse();
    }

    @Test
    void rejectsInvalidContribution() {
        UUID id = UUID.randomUUID();

        client.post().uri("/goals/{id}/contributions", id)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"amount":0}
                        """)
                .exchange()
                .expectStatus().isBadRequest();

        verify(service, never()).contribute(any(), any());
    }

    @Test
    void removesContribution() {
        UUID id = UUID.randomUUID();

        client.delete().uri("/goal-contributions/{id}", id)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Contribution removed successfully");

        verify(service).removeContribution(id);
    }

    private String validGoalBody() {
        return """
                {
                  "title":"Reserva",
                  "accountId":"ACC-1",
                  "mode":"FIXED",
                  "amount":1000.00,
                  "initialBalance":0,
                  "objective":5000.00,
                  "periodMonth":"2026-11",
                  "active":true,
                  "paused":false,
                  "reserve":true
                }
                """;
    }
}
