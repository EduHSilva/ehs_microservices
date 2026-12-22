package com.edu.silva.budgets.services;

import com.edu.silva.budgets.domain.dtos.responses.BudgetResponseDTO;
import com.edu.silva.budgets.domain.dtos.responses.DashboardKanbanResponseDTO;
import com.edu.silva.budgets.domain.dtos.responses.DashboardResponseDTO;
import com.edu.silva.budgets.domain.entities.Budget;
import com.edu.silva.budgets.domain.enums.BudgetStatus;
import com.edu.silva.budgets.infra.config.TenantFilter;
import com.edu.silva.budgets.repositories.BudgetRepository;
import com.edu.silva.budgets.services.impl.DashboardServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.sql.ResultSet;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DashboardServiceImplTest {

    @Mock
    private JdbcTemplate jdbc;
    @Mock
    private BudgetRepository repository;
    @Mock
    private TenantFilter tenantFilter;

    @InjectMocks
    private DashboardServiceImpl service;

    private UUID userId;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
    }

    @Test
    void shouldReturnAggregatedDashboardData() {
        when(tenantFilter.currentUserId()).thenReturn(userId);
        DashboardResponseDTO aggregated = new DashboardResponseDTO(4, 2, 1, 150.5);
        when(jdbc.query(anyString(), ArgumentMatchers.<RowMapper<DashboardResponseDTO>>any(), any(Object[].class)))
                .thenReturn(List.of(aggregated));

        Budget recent = budget("Recente", BudgetStatus.APPROVED);
        when(repository.findTop5ByOrderByCreatedDateDesc()).thenReturn(List.of(recent));

        DashboardResponseDTO result = service.getData();

        verify(tenantFilter).apply();
        verify(tenantFilter).currentUserId();
        assertThat(result.getTotalClients()).isEqualTo(4);
        assertThat(result.getPendingServices()).isEqualTo(2);
        assertThat(result.getWorkingServices()).isEqualTo(1);
        assertThat(result.getTotalReceived()).isEqualTo(150.5);
        assertThat(result.getRecentServices()).extracting(BudgetResponseDTO::getTitle)
                .containsExactly("Recente");
    }

    @Test
    void shouldMapAggregatedColumnsFromResultSet() {
        when(tenantFilter.currentUserId()).thenReturn(userId);
        when(jdbc.query(anyString(), ArgumentMatchers.<RowMapper<DashboardResponseDTO>>any(), any(Object[].class)))
                .thenAnswer(invocation -> {
                    @SuppressWarnings("unchecked")
                    RowMapper<DashboardResponseDTO> mapper = invocation.getArgument(1);
                    ResultSet rs = mock(ResultSet.class);
                    when(rs.getInt("totalClients")).thenReturn(10);
                    when(rs.getInt("pendingServices")).thenReturn(3);
                    when(rs.getInt("workingServices")).thenReturn(2);
                    when(rs.getDouble("totalRecieved")).thenReturn(999.99);
                    return List.of(mapper.mapRow(rs, 0));
                });
        when(repository.findTop5ByOrderByCreatedDateDesc()).thenReturn(List.of());

        DashboardResponseDTO result = service.getData();

        assertThat(result.getTotalClients()).isEqualTo(10);
        assertThat(result.getPendingServices()).isEqualTo(3);
        assertThat(result.getWorkingServices()).isEqualTo(2);
        assertThat(result.getTotalReceived()).isEqualTo(999.99);
        assertThat(result.getRecentServices()).isEmpty();
    }

    @Test
    void shouldReturnKanbanColumnsByStatus() {
        Budget approved = budget("Aprovado", BudgetStatus.APPROVED);
        Budget working = budget("Em andamento", BudgetStatus.WORKING);
        Budget done = budget("Concluído", BudgetStatus.DONE);
        when(repository.findByStatusOrderByKanbanOrder(BudgetStatus.APPROVED)).thenReturn(List.of(approved));
        when(repository.findByStatusOrderByKanbanOrder(BudgetStatus.WORKING)).thenReturn(List.of(working));
        when(repository.findByStatusOrderByKanbanOrder(BudgetStatus.DONE)).thenReturn(List.of(done));

        DashboardKanbanResponseDTO result = service.getDataKanban();

        verify(tenantFilter).apply();
        assertThat(result.getNews()).extracting(BudgetResponseDTO::getTitle).containsExactly("Aprovado");
        assertThat(result.getWorking()).extracting(BudgetResponseDTO::getTitle).containsExactly("Em andamento");
        assertThat(result.getDone()).extracting(BudgetResponseDTO::getTitle).containsExactly("Concluído");
    }

    @Test
    void shouldReturnEmptyKanbanWhenThereAreNoBudgets() {
        when(repository.findByStatusOrderByKanbanOrder(any(BudgetStatus.class))).thenReturn(List.of());

        DashboardKanbanResponseDTO result = service.getDataKanban();

        assertThat(result.getNews()).isEmpty();
        assertThat(result.getWorking()).isEmpty();
        assertThat(result.getDone()).isEmpty();
    }

    private Budget budget(String title, BudgetStatus status) {
        Budget budget = new Budget();
        budget.setId(UUID.randomUUID());
        budget.setTitle(title);
        budget.setStatus(status);
        return budget;
    }
}
