package com.edu.silva.budgets.controllers;

import com.edu.silva.budgets.domain.dtos.responses.FinanceAccountOptionDTO;
import com.edu.silva.budgets.domain.dtos.responses.FinanceSettingsResponseDTO;
import com.edu.silva.budgets.domain.dtos.responses.IncomeCategoryOptionDTO;
import com.edu.silva.budgets.infra.exceptions.CustomExceptions;
import com.edu.silva.budgets.infra.exceptions.GlobalExceptionsHandler;
import com.edu.silva.budgets.services.FinanceSettingsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.client.RestTestClient;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FinanceSettingsControllerTest {

    private RestTestClient client;

    @Mock
    private FinanceSettingsService service;

    @BeforeEach
    void setUp() {
        client = RestTestClient.bindToController(new FinanceSettingsController(service))
                .configureServer(builder -> builder.setControllerAdvice(new GlobalExceptionsHandler()))
                .defaultHeader("Content-Type", "application/json")
                .build();
    }

    @Test
    void shouldGetSettings() {
        when(service.getSettings()).thenReturn(
                new FinanceSettingsResponseDTO(true, "acc-1", UUID.randomUUID(), true));

        client.get()
                .uri("/finance-settings")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.data.syncEnabled").isEqualTo(true)
                .jsonPath("$.data.accountId").isEqualTo("acc-1")
                .jsonPath("$.data.planActive").isEqualTo(true);
    }

    @Test
    void shouldUpdateSettings() {
        UUID categoryId = UUID.randomUUID();
        when(service.updateSettings(any())).thenReturn(
                new FinanceSettingsResponseDTO(true, "acc-1", categoryId, true));

        client.put()
                .uri("/finance-settings")
                .body("""
                        {"syncEnabled":true,"accountId":"acc-1","categoryId":"%s"}
                        """.formatted(categoryId))
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.data.syncEnabled").isEqualTo(true)
                .jsonPath("$.data.categoryId").isEqualTo(categoryId.toString());
    }

    @Test
    void shouldRejectInvalidUpdateBody() {
        client.put()
                .uri("/finance-settings")
                .body("""
                        {"accountId":"acc-1"}
                        """)
                .exchange()
                .expectStatus().isBadRequest();
    }

    @Test
    void shouldMapPlanLimitTo402WithContractBody() {
        when(service.updateSettings(any())).thenThrow(
                new CustomExceptions.PlanLimitExceededException(
                        "financesIntegration", 0, null, "Disponível no plano pago"));

        client.put()
                .uri("/finance-settings")
                .body("""
                        {"syncEnabled":true,"accountId":"acc-1","categoryId":"%s"}
                        """.formatted(UUID.randomUUID()))
                .exchange()
                .expectStatus().isEqualTo(402)
                .expectBody()
                .jsonPath("$.code").isEqualTo("PLAN_LIMIT_EXCEEDED")
                .jsonPath("$.feature").isEqualTo("financesIntegration")
                .jsonPath("$.limit").isEqualTo(0)
                .jsonPath("$.message").isEqualTo("Disponível no plano pago");
    }

    @Test
    void shouldMapFinanceIntegrationFailureStatus() {
        when(service.listPjAccounts()).thenThrow(
                new CustomExceptions.FinanceIntegrationException(503, "Serviço financeiro indisponível"));

        client.get()
                .uri("/finance-settings/accounts")
                .exchange()
                .expectStatus().isEqualTo(503)
                .expectBody()
                .jsonPath("$.message").isEqualTo("Serviço financeiro indisponível");
    }

    @Test
    void shouldListAccounts() {
        when(service.listPjAccounts()).thenReturn(List.of(
                new FinanceAccountOptionDTO("acc-1", "Empresa", "BRL")));

        client.get()
                .uri("/finance-settings/accounts")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.data[0].id").isEqualTo("acc-1")
                .jsonPath("$.data[0].name").isEqualTo("Empresa");
    }

    @Test
    void shouldCreateAccountWith201() {
        when(service.createPjAccount(any())).thenReturn(
                new FinanceAccountOptionDTO("acc-new", "Nova PJ", "BRL"));

        client.post()
                .uri("/finance-settings/accounts")
                .body("""
                        {"name":"Nova PJ"}
                        """)
                .exchange()
                .expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.data.id").isEqualTo("acc-new");
    }

    @Test
    void shouldListIncomeCategories() {
        UUID id = UUID.randomUUID();
        when(service.listIncomeCategories()).thenReturn(List.of(
                new IncomeCategoryOptionDTO(id, "Serviços", "#0f0", "services")));

        client.get()
                .uri("/finance-settings/categories")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.data[0].id").isEqualTo(id.toString())
                .jsonPath("$.data[0].title").isEqualTo("Serviços");
    }
}
