package com.edu.silva.budgets.controllers;

import com.edu.silva.budgets.domain.dtos.responses.BudgetResponseDTO;
import com.edu.silva.budgets.domain.dtos.responses.DashboardKanbanResponseDTO;
import com.edu.silva.budgets.domain.dtos.responses.DashboardResponseDTO;
import com.edu.silva.budgets.domain.enums.BudgetStatus;
import com.edu.silva.budgets.services.DashboardService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.client.RestTestClient;

import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DashboardControllerTest {

    private RestTestClient client;

    @Mock
    private DashboardService service;

    @BeforeEach
    void setUp() {
        client = RestTestClient.bindToController(new DashboardController(service)).build();
    }

    @Test
    void shouldReturnDashboardData() {
        DashboardResponseDTO dto = new DashboardResponseDTO(5, 2, 1, 250.0);
        when(service.getData()).thenReturn(dto);

        client.get()
                .uri("/dashboard")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Find data successfully")
                .jsonPath("$.data.totalClients").isEqualTo(5)
                .jsonPath("$.data.pendingServices").isEqualTo(2)
                .jsonPath("$.data.workingServices").isEqualTo(1)
                .jsonPath("$.data.totalReceived").isEqualTo(250.0);

        verify(service).getData();
    }

    @Test
    void shouldReturnDashboardKanbanData() {
        BudgetResponseDTO budget = new BudgetResponseDTO();
        budget.setTitle("Aprovado");
        budget.setStatus(BudgetStatus.APPROVED);
        DashboardKanbanResponseDTO dto = new DashboardKanbanResponseDTO(
                List.of(budget), List.of(), List.of());
        when(service.getDataKanban()).thenReturn(dto);

        client.get()
                .uri("/dashboard/kanban")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Find data successfully")
                .jsonPath("$.data.news[0].title").isEqualTo("Aprovado")
                .jsonPath("$.data.news[0].status").isEqualTo("APPROVED")
                .jsonPath("$.data.working").isArray()
                .jsonPath("$.data.done").isArray();

        verify(service).getDataKanban();
    }
}
