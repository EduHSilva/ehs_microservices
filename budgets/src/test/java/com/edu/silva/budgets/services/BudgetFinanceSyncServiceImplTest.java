package com.edu.silva.budgets.services;

import com.edu.silva.budgets.client.CreateIncomeCommand;
import com.edu.silva.budgets.client.FinancesClient;
import com.edu.silva.budgets.client.IncomeTransactionResult;
import com.edu.silva.budgets.domain.dtos.responses.BudgetResponseDTO;
import com.edu.silva.budgets.domain.entities.Budget;
import com.edu.silva.budgets.domain.entities.Client;
import com.edu.silva.budgets.domain.entities.FinanceSettings;
import com.edu.silva.budgets.domain.enums.FinanceSyncStatus;
import com.edu.silva.budgets.domain.enums.PaymentStatus;
import com.edu.silva.budgets.infra.config.TenantFilter;
import com.edu.silva.budgets.infra.config.UserContext;
import com.edu.silva.budgets.infra.exceptions.CustomExceptions;
import com.edu.silva.budgets.infra.plan.BudgetsPlanGate;
import com.edu.silva.budgets.repositories.BudgetRepository;
import com.edu.silva.budgets.repositories.FinanceSettingsRepository;
import com.edu.silva.budgets.services.impl.BudgetFinanceSyncServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BudgetFinanceSyncServiceImplTest {

    @Mock
    private BudgetRepository budgetRepository;
    @Mock
    private FinanceSettingsRepository financeSettingsRepository;
    @Mock
    private FinancesClient financesClient;
    @Mock
    private BudgetsPlanGate planGate;
    @Mock
    private TenantFilter tenantFilter;

    private BudgetFinanceSyncServiceImpl service;
    private UUID userId;
    private UUID budgetId;
    private UUID categoryId;
    private Budget budget;
    private FinanceSettings settings;

    @BeforeEach
    void setUp() {
        service = new BudgetFinanceSyncServiceImpl(
                budgetRepository, financeSettingsRepository, financesClient, planGate, tenantFilter);
        userId = UUID.randomUUID();
        budgetId = UUID.randomUUID();
        categoryId = UUID.randomUUID();
        UserContext.setUser(userId);

        Client client = new Client();
        client.setId(UUID.randomUUID());
        client.setName("Cliente Teste");

        budget = new Budget();
        budget.setId(budgetId);
        budget.setUserId(userId);
        budget.setTitle("Proposta Comercial");
        budget.setClient(client);
        budget.setPaymentStatus(PaymentStatus.PAID);
        budget.setPaymentAmountCents(2655L);
        budget.setPaymentBaseAmountCents(2550L);
        budget.setPaymentFeeAmountCents(105L);
        budget.setPaidAt(Instant.parse("2026-01-10T02:30:00Z"));

        settings = new FinanceSettings();
        settings.setUserId(userId);
        settings.setSyncEnabled(true);
        settings.setAccountId("acc-pj");
        settings.setCategoryId(categoryId);
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    private void stubEligibleSettings() {
        when(financeSettingsRepository.findById(userId)).thenReturn(Optional.of(settings));
        when(planGate.isFinancesIntegrationAllowed(userId)).thenReturn(true);
    }

    @Test
    void shouldIgnoreBudgetThatIsNotPaid() {
        budget.setPaymentStatus(PaymentStatus.PENDING);

        service.syncIfEligible(budget);

        verifyNoInteractions(budgetRepository, financeSettingsRepository, financesClient, planGate);
    }

    @Test
    void shouldIgnoreBudgetAlreadySynced() {
        budget.setFinanceSyncStatus(FinanceSyncStatus.SYNCED);

        service.syncIfEligible(budget);

        verifyNoInteractions(budgetRepository, financeSettingsRepository, financesClient, planGate);
    }

    @Test
    void shouldMarkSkippedWhenSettingsMissing() {
        when(financeSettingsRepository.findById(userId)).thenReturn(Optional.empty());

        service.syncIfEligible(budget);

        assertThat(budget.getFinanceSyncStatus()).isEqualTo(FinanceSyncStatus.SKIPPED);
        assertThat(budget.getFinanceSyncError()).isNull();
        verify(budgetRepository).save(budget);
        verifyNoInteractions(financesClient, planGate);
    }

    @Test
    void shouldMarkSkippedWhenSyncDisabled() {
        settings.setSyncEnabled(false);
        when(financeSettingsRepository.findById(userId)).thenReturn(Optional.of(settings));

        service.syncIfEligible(budget);

        assertThat(budget.getFinanceSyncStatus()).isEqualTo(FinanceSyncStatus.SKIPPED);
        verify(budgetRepository).save(budget);
        verifyNoInteractions(financesClient, planGate);
    }

    @Test
    void shouldMarkSkippedWhenPlanIsNotActive() {
        settings.setAccountId("acc-pj");
        when(financeSettingsRepository.findById(userId)).thenReturn(Optional.of(settings));
        when(planGate.isFinancesIntegrationAllowed(userId)).thenReturn(false);

        service.syncIfEligible(budget);

        assertThat(budget.getFinanceSyncStatus()).isEqualTo(FinanceSyncStatus.SKIPPED);
        verify(budgetRepository).save(budget);
        verifyNoInteractions(financesClient);
    }

    @Test
    void shouldSyncPaidBudgetUsingBaseAmountAndSaoPauloDate() {
        UUID transactionId = UUID.randomUUID();
        stubEligibleSettings();
        when(financesClient.createIncome(any(), any()))
                .thenReturn(new IncomeTransactionResult(transactionId, true));

        service.syncIfEligible(budget);

        ArgumentCaptor<CreateIncomeCommand> captor = ArgumentCaptor.forClass(CreateIncomeCommand.class);
        verify(financesClient).createIncome(org.mockito.ArgumentMatchers.eq(userId), captor.capture());
        CreateIncomeCommand command = captor.getValue();
        assertThat(command.accountId()).isEqualTo("acc-pj");
        assertThat(command.categoryId()).isEqualTo(categoryId);
        assertThat(command.value()).isEqualByComparingTo(new BigDecimal("25.50"));
        assertThat(command.title()).isEqualTo("Orçamento Proposta Comercial - Cliente Teste");
        assertThat(command.executionDate()).isEqualTo(LocalDate.of(2026, 1, 9));
        assertThat(command.importKey()).isEqualTo(budgetId.toString());

        assertThat(budget.getFinanceSyncStatus()).isEqualTo(FinanceSyncStatus.SYNCED);
        assertThat(budget.getFinanceTransactionId()).isEqualTo(transactionId);
        assertThat(budget.getFinanceSyncedAt()).isNotNull();
        assertThat(budget.getFinanceSyncError()).isNull();
        verify(budgetRepository).save(budget);
    }

    @Test
    void shouldMarkFailedWithSanitizedFinanceError() {
        stubEligibleSettings();
        when(financesClient.createIncome(any(), any()))
                .thenThrow(new CustomExceptions.FinanceIntegrationException(
                        503, "Serviço financeiro indisponível"));

        service.syncIfEligible(budget);

        assertThat(budget.getFinanceSyncStatus()).isEqualTo(FinanceSyncStatus.FAILED);
        assertThat(budget.getFinanceSyncError()).isEqualTo("Serviço financeiro indisponível");
        assertThat(budget.getFinanceSyncedAt()).isNull();
        verify(budgetRepository).save(budget);
    }

    @Test
    void shouldNotLeakUnexpectedExceptionMessageWhenSyncFails() {
        stubEligibleSettings();
        when(financesClient.createIncome(any(), any()))
                .thenThrow(new IllegalStateException("detalhe interno sensível"));

        service.syncIfEligible(budget);

        assertThat(budget.getFinanceSyncStatus()).isEqualTo(FinanceSyncStatus.FAILED);
        assertThat(budget.getFinanceSyncError()).isEqualTo("Falha ao sincronizar com o Finanças");
        assertThat(budget.getFinanceSyncError()).doesNotContain("sensível");
    }

    @Test
    void shouldFailWhenPaidAmountIsUnavailable() {
        budget.setPaymentBaseAmountCents(null);
        budget.setPaymentAmountCents(null);
        stubEligibleSettings();

        service.syncIfEligible(budget);

        assertThat(budget.getFinanceSyncStatus()).isEqualTo(FinanceSyncStatus.FAILED);
        assertThat(budget.getFinanceSyncError()).isEqualTo("Valor pago indisponível para sincronização");
        verifyNoInteractions(financesClient);
    }

    @Test
    void shouldTruncateLongSyncError() {
        stubEligibleSettings();
        String longMessage = "x".repeat(600);
        when(financesClient.createIncome(any(), any()))
                .thenThrow(new CustomExceptions.FinanceIntegrationException(400, longMessage));

        service.syncIfEligible(budget);

        assertThat(budget.getFinanceSyncStatus()).isEqualTo(FinanceSyncStatus.FAILED);
        assertThat(budget.getFinanceSyncError()).hasSize(500);
    }

    @Test
    void retryShouldRejectBudgetNotFound() {
        when(budgetRepository.findByIdAndUserId(budgetId, userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.retrySync(budgetId))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class);
    }

    @Test
    void retryShouldRejectNonPaidBudget() {
        budget.setPaymentStatus(PaymentStatus.PENDING);
        when(budgetRepository.findByIdAndUserId(budgetId, userId)).thenReturn(Optional.of(budget));

        assertThatThrownBy(() -> service.retrySync(budgetId))
                .isInstanceOf(CustomExceptions.ConflictException.class);
        verifyNoInteractions(planGate, financesClient);
    }

    @Test
    void retryShouldReturnExistingSyncedBudgetWithoutCallingFinances() {
        budget.setFinanceSyncStatus(FinanceSyncStatus.SYNCED);
        UUID transactionId = UUID.randomUUID();
        budget.setFinanceTransactionId(transactionId);
        when(budgetRepository.findByIdAndUserId(budgetId, userId)).thenReturn(Optional.of(budget));

        BudgetResponseDTO response = service.retrySync(budgetId);

        assertThat(response.getFinanceSyncStatus()).isEqualTo(FinanceSyncStatus.SYNCED);
        assertThat(response.getFinanceTransactionId()).isEqualTo(transactionId);
        verifyNoInteractions(planGate, financeSettingsRepository, financesClient);
    }

    @Test
    void retryShouldRequirePaidPlan() {
        when(budgetRepository.findByIdAndUserId(budgetId, userId)).thenReturn(Optional.of(budget));
        doThrow(new CustomExceptions.PlanLimitExceededException(
                BudgetsPlanGate.FEATURE_FINANCES_INTEGRATION, 0, null, "plano pago"))
                .when(planGate).requireFinancesIntegration(userId);

        assertThatThrownBy(() -> service.retrySync(budgetId))
                .isInstanceOf(CustomExceptions.PlanLimitExceededException.class);
        verifyNoInteractions(financeSettingsRepository, financesClient);
    }

    @Test
    void retryShouldRequireEnabledSettings() {
        when(budgetRepository.findByIdAndUserId(budgetId, userId)).thenReturn(Optional.of(budget));
        when(financeSettingsRepository.findById(userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.retrySync(budgetId))
                .isInstanceOf(CustomExceptions.ConflictException.class);

        settings.setSyncEnabled(false);
        when(financeSettingsRepository.findById(userId)).thenReturn(Optional.of(settings));

        assertThatThrownBy(() -> service.retrySync(budgetId))
                .isInstanceOf(CustomExceptions.ConflictException.class);
        verifyNoInteractions(financesClient);
    }

    @Test
    void retryShouldRequireCompleteSettings() {
        settings.setAccountId(" ");
        when(budgetRepository.findByIdAndUserId(budgetId, userId)).thenReturn(Optional.of(budget));
        when(financeSettingsRepository.findById(userId)).thenReturn(Optional.of(settings));

        assertThatThrownBy(() -> service.retrySync(budgetId))
                .isInstanceOf(CustomExceptions.ConflictException.class);
        verifyNoInteractions(financesClient);
    }

    @Test
    void retryShouldSyncAndReturnUpdatedBudget() {
        UUID transactionId = UUID.randomUUID();
        when(budgetRepository.findByIdAndUserId(budgetId, userId)).thenReturn(Optional.of(budget));
        when(financeSettingsRepository.findById(userId)).thenReturn(Optional.of(settings));
        when(financesClient.createIncome(any(), any()))
                .thenReturn(new IncomeTransactionResult(transactionId, true));

        BudgetResponseDTO response = service.retrySync(budgetId);

        assertThat(response.getFinanceSyncStatus()).isEqualTo(FinanceSyncStatus.SYNCED);
        assertThat(response.getFinanceTransactionId()).isEqualTo(transactionId);
        assertThat(response.getFinanceSyncError()).isNull();
        verify(tenantFilter).apply();
        verify(planGate).requireFinancesIntegration(userId);
        verify(budgetRepository).save(budget);
    }

    @Test
    void retryShouldPersistFailureAndReturnIt() {
        when(budgetRepository.findByIdAndUserId(budgetId, userId)).thenReturn(Optional.of(budget));
        when(financeSettingsRepository.findById(userId)).thenReturn(Optional.of(settings));
        when(financesClient.createIncome(any(), any()))
                .thenThrow(new CustomExceptions.FinanceIntegrationException(
                        503, "Serviço financeiro indisponível"));

        BudgetResponseDTO response = service.retrySync(budgetId);

        assertThat(response.getFinanceSyncStatus()).isEqualTo(FinanceSyncStatus.FAILED);
        assertThat(response.getFinanceSyncError()).isEqualTo("Serviço financeiro indisponível");
        verify(budgetRepository).save(budget);
    }

    @Test
    void shouldBuildTitleTruncatedTo255() {
        budget.setTitle("T".repeat(300));
        budget.setClient(null);
        stubEligibleSettings();
        when(financesClient.createIncome(any(), any()))
                .thenReturn(new IncomeTransactionResult(UUID.randomUUID(), true));

        service.syncIfEligible(budget);

        ArgumentCaptor<CreateIncomeCommand> captor = ArgumentCaptor.forClass(CreateIncomeCommand.class);
        verify(financesClient).createIncome(any(), captor.capture());
        assertThat(captor.getValue().title()).hasSize(255);
    }

}
