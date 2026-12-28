package com.edu.silva.budgets.services;

import com.edu.silva.budgets.client.PaymentsClient;
import com.edu.silva.budgets.domain.dtos.ItemDTO;
import com.edu.silva.budgets.domain.dtos.requests.NewBudgetRequestDTO;
import com.edu.silva.budgets.domain.dtos.requests.UpdateBudgetRequestDTO;
import com.edu.silva.budgets.domain.dtos.responses.BudgetResponseDTO;
import com.edu.silva.budgets.domain.entities.Budget;
import com.edu.silva.budgets.domain.entities.Client;
import com.edu.silva.budgets.domain.enums.BudgetStatus;
import com.edu.silva.budgets.infra.config.TenantFilter;
import com.edu.silva.budgets.infra.config.UserContext;
import com.edu.silva.budgets.infra.exceptions.CustomExceptions;
import com.edu.silva.budgets.repositories.BudgetRepository;
import com.edu.silva.budgets.repositories.ClientRepository;
import com.edu.silva.budgets.services.impl.BudgetServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BudgetServiceImplPublicLinkTest {

    @Mock
    private BudgetRepository repository;
    @Mock
    private ClientRepository clientRepository;
    @Mock
    private TenantFilter tenantFilter;
    @Mock
    private PaymentsClient paymentsClient;
    @Mock
    private BudgetFinanceSyncService financeSyncService;

    private BudgetServiceImpl service;
    private UUID userId;
    private UUID budgetId;
    private UUID clientId;
    private Client client;
    private Budget budget;

    @BeforeEach
    void setUp() {
        service = new BudgetServiceImpl(
                repository, clientRepository, tenantFilter, paymentsClient, financeSyncService,
                "https://app.example.com", "/app/budgets/approval/", 30);
        userId = UUID.randomUUID();
        budgetId = UUID.randomUUID();
        clientId = UUID.randomUUID();
        UserContext.setUser(userId);
        lenient().when(tenantFilter.currentUserId()).thenReturn(userId);

        client = new Client();
        client.setId(clientId);
        client.setName("Cliente");
        client.setUserId(userId);

        budget = new Budget();
        budget.setId(budgetId);
        budget.setUserId(userId);
        budget.setClient(client);
        budget.setTitle("Orçamento");
        budget.setStatus(BudgetStatus.WAITING);
        budget.setValidate(7);
        budget.setApprovalToken(UUID.randomUUID());
        budget.setApprovalTokenExpiresAt(Instant.now().plus(1, ChronoUnit.DAYS));
        budget.setItems(new ArrayList<>());
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    void shouldSetApprovalExpiryFromValidateDaysOnSave() {
        NewBudgetRequestDTO request = new NewBudgetRequestDTO(
                "Proposta", clientId, 5, "Descrição",
                List.of(new ItemDTO(null, "Item", null, 1, 10.0, 0)), null, null);
        when(clientRepository.findByIdAndUserId(clientId, userId)).thenReturn(Optional.of(client));
        when(repository.save(any(Budget.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Instant before = Instant.now();
        BudgetResponseDTO result = service.save(request);
        Instant after = Instant.now();

        Instant expiresAt = result.getApprovalTokenExpiresAt();
        assertThat(expiresAt).isNotNull();
        assertThat(expiresAt).isAfterOrEqualTo(before.plus(5, ChronoUnit.DAYS));
        assertThat(expiresAt).isBeforeOrEqualTo(after.plus(5, ChronoUnit.DAYS));
    }

    @Test
    void shouldUseConfiguredFallbackTtlWhenValidateIsNotPositive() {
        BudgetServiceImpl customService = new BudgetServiceImpl(
                repository, clientRepository, tenantFilter, paymentsClient, financeSyncService,
                "https://app.example.com", "/app/budgets/approval/", 3);
        NewBudgetRequestDTO request = new NewBudgetRequestDTO(
                "Proposta", clientId, 0, "Descrição",
                List.of(new ItemDTO(null, "Item", null, 1, 10.0, 0)), null, null);
        when(clientRepository.findByIdAndUserId(clientId, userId)).thenReturn(Optional.of(client));
        when(repository.save(any(Budget.class))).thenAnswer(invocation -> invocation.getArgument(0));

        BudgetResponseDTO result = customService.save(request);

        Instant expiresAt = result.getApprovalTokenExpiresAt();
        assertThat(expiresAt).isNotNull();
        assertThat(expiresAt).isCloseTo(Instant.now().plus(3, ChronoUnit.DAYS), within(Duration.ofSeconds(5)));
    }

    @Test
    void shouldRegenerateExpiryWhenValidateChangesOnUpdate() {
        UUID oldToken = budget.getApprovalToken();
        Instant oldExpiry = budget.getApprovalTokenExpiresAt();
        UpdateBudgetRequestDTO request = new UpdateBudgetRequestDTO(
                "Orçamento", null, 15, List.of(), null, null, null, null);
        when(repository.findByIdAndUserId(budgetId, userId)).thenReturn(Optional.of(budget));
        when(repository.save(any(Budget.class))).thenAnswer(invocation -> invocation.getArgument(0));

        BudgetResponseDTO result = service.update(budgetId, request);

        assertThat(budget.getApprovalToken()).isEqualTo(oldToken);
        assertThat(budget.getApprovalTokenExpiresAt()).isAfter(oldExpiry);
        assertThat(result.getApprovalTokenExpiresAt()).isCloseTo(
                Instant.now().plus(15, ChronoUnit.DAYS), within(Duration.ofSeconds(5)));
    }

    @Test
    void shouldPreserveExpiryWhenValidateIsUnchangedOnUpdate() {
        Instant oldExpiry = budget.getApprovalTokenExpiresAt();
        UpdateBudgetRequestDTO request = new UpdateBudgetRequestDTO(
                "Orçamento editado", null, 7, List.of(), null, null, null, null);
        when(repository.findByIdAndUserId(budgetId, userId)).thenReturn(Optional.of(budget));
        when(repository.save(any(Budget.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.update(budgetId, request);

        assertThat(budget.getApprovalTokenExpiresAt()).isEqualTo(oldExpiry);
    }

    @Test
    void shouldReturnBudgetWhenPublicLinkIsNotExpired() {
        UUID token = budget.getApprovalToken();
        when(repository.findByApprovalToken(token)).thenReturn(Optional.of(budget));

        BudgetResponseDTO result = service.findByApprovalToken(token);

        assertThat(result.getId()).isEqualTo(budgetId);
        assertThat(result.getApprovalTokenExpiresAt()).isEqualTo(budget.getApprovalTokenExpiresAt());
    }

    @Test
    void shouldRejectExpiredPublicLinkWithGone() {
        UUID token = budget.getApprovalToken();
        budget.setApprovalTokenExpiresAt(Instant.now().minusSeconds(1));
        when(repository.findByApprovalToken(token)).thenReturn(Optional.of(budget));

        assertThatThrownBy(() -> service.findByApprovalToken(token))
                .isInstanceOf(CustomExceptions.GoneException.class)
                .hasMessage("Link público expirado");
    }

    @Test
    void shouldRejectPublicDecisionWhenLinkIsExpired() {
        UUID token = budget.getApprovalToken();
        budget.setApprovalTokenExpiresAt(Instant.now().minusSeconds(1));
        when(repository.findByApprovalToken(token)).thenReturn(Optional.of(budget));

        assertThatThrownBy(() -> service.decideByApprovalToken(token, BudgetStatus.APPROVED))
                .isInstanceOf(CustomExceptions.GoneException.class)
                .hasMessage("Link público expirado");

        verify(repository, never()).save(any(Budget.class));
    }

    @Test
    void shouldRejectRepeatedPublicDecision() {
        UUID token = budget.getApprovalToken();
        budget.setStatus(BudgetStatus.APPROVED);
        when(repository.findByApprovalToken(token)).thenReturn(Optional.of(budget));

        assertThatThrownBy(() -> service.decideByApprovalToken(token, BudgetStatus.APPROVED))
                .isInstanceOf(CustomExceptions.InvalidStatusException.class);

        verify(repository, never()).save(any(Budget.class));
    }

    @Test
    void shouldAllowPublicDecisionFromSendStatus() {
        UUID token = budget.getApprovalToken();
        budget.setStatus(BudgetStatus.SEND);
        when(repository.findByApprovalToken(token)).thenReturn(Optional.of(budget));
        when(repository.save(any(Budget.class))).thenAnswer(invocation -> invocation.getArgument(0));

        BudgetResponseDTO result = service.decideByApprovalToken(token, BudgetStatus.DENY);

        assertThat(result.getStatus()).isEqualTo(BudgetStatus.DENY);
    }

    @Test
    void shouldRegenerateApprovalTokenForOwner() {
        UUID oldToken = budget.getApprovalToken();
        Instant oldExpiry = budget.getApprovalTokenExpiresAt();
        when(repository.findByIdAndUserId(budgetId, userId)).thenReturn(Optional.of(budget));
        when(repository.save(any(Budget.class))).thenAnswer(invocation -> invocation.getArgument(0));

        BudgetResponseDTO result = service.regenerateApprovalToken(budgetId);

        verify(tenantFilter).apply();
        assertThat(budget.getApprovalToken()).isNotEqualTo(oldToken);
        assertThat(result.getApprovalToken()).isEqualTo(budget.getApprovalToken());
        assertThat(budget.getApprovalTokenExpiresAt()).isAfter(oldExpiry);
        assertThat(budget.getApprovalTokenExpiresAt()).isCloseTo(
                Instant.now().plus(7, ChronoUnit.DAYS), within(Duration.ofSeconds(5)));
        verify(repository).save(budget);
    }

    @Test
    void shouldNotRegenerateApprovalTokenFromAnotherTenant() {
        when(repository.findByIdAndUserId(budgetId, userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.regenerateApprovalToken(budgetId))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("Budget não encontrado: " + budgetId);

        verify(repository, never()).save(any(Budget.class));
    }

    @Test
    void shouldFillExpiryWhenLegacyBudgetHasTokenWithoutExpiry() {
        budget.setApprovalTokenExpiresAt(null);
        UpdateBudgetRequestDTO request = new UpdateBudgetRequestDTO(
                "Orçamento", null, 7, List.of(), null, null, null, null);
        when(repository.findByIdAndUserId(budgetId, userId)).thenReturn(Optional.of(budget));
        when(repository.save(any(Budget.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.update(budgetId, request);

        assertThat(budget.getApprovalTokenExpiresAt()).isCloseTo(
                Instant.now().plus(7, ChronoUnit.DAYS), within(Duration.ofSeconds(5)));
    }
}
