package com.edu.silva.budgets.services;

import com.edu.silva.budgets.client.FinanceAccountResult;
import com.edu.silva.budgets.client.FinancesClient;
import com.edu.silva.budgets.client.IncomeCategoryResult;
import com.edu.silva.budgets.domain.dtos.requests.CreatePjAccountRequestDTO;
import com.edu.silva.budgets.domain.dtos.requests.UpdateFinanceSettingsRequestDTO;
import com.edu.silva.budgets.domain.dtos.responses.FinanceAccountOptionDTO;
import com.edu.silva.budgets.domain.dtos.responses.FinanceSettingsResponseDTO;
import com.edu.silva.budgets.domain.dtos.responses.IncomeCategoryOptionDTO;
import com.edu.silva.budgets.domain.entities.FinanceSettings;
import com.edu.silva.budgets.infra.config.UserContext;
import com.edu.silva.budgets.infra.exceptions.CustomExceptions;
import com.edu.silva.budgets.infra.plan.BudgetsPlanGate;
import com.edu.silva.budgets.repositories.FinanceSettingsRepository;
import com.edu.silva.budgets.services.impl.FinanceSettingsServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FinanceSettingsServiceImplTest {

    @Mock
    private FinanceSettingsRepository repository;
    @Mock
    private FinancesClient financesClient;
    @Mock
    private BudgetsPlanGate planGate;

    private FinanceSettingsServiceImpl service;
    private UUID userId;

    @BeforeEach
    void setUp() {
        service = new FinanceSettingsServiceImpl(repository, financesClient, planGate);
        userId = UUID.randomUUID();
        UserContext.setUser(userId);
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    void shouldReturnDefaultsWhenSettingsDoNotExist() {
        when(repository.findById(userId)).thenReturn(Optional.empty());
        when(planGate.isFinancesIntegrationAllowed(userId)).thenReturn(true);

        FinanceSettingsResponseDTO response = service.getSettings();

        assertThat(response.syncEnabled()).isFalse();
        assertThat(response.accountId()).isNull();
        assertThat(response.categoryId()).isNull();
        assertThat(response.planActive()).isTrue();
    }

    @Test
    void shouldReturnStoredSettings() {
        UUID categoryId = UUID.randomUUID();
        FinanceSettings settings = new FinanceSettings();
        settings.setUserId(userId);
        settings.setSyncEnabled(true);
        settings.setAccountId("acc-1");
        settings.setCategoryId(categoryId);
        when(repository.findById(userId)).thenReturn(Optional.of(settings));
        when(planGate.isFinancesIntegrationAllowed(userId)).thenReturn(false);

        FinanceSettingsResponseDTO response = service.getSettings();

        assertThat(response.syncEnabled()).isTrue();
        assertThat(response.accountId()).isEqualTo("acc-1");
        assertThat(response.categoryId()).isEqualTo(categoryId);
        assertThat(response.planActive()).isFalse();
    }

    @Test
    void shouldRequirePlanToEnableSync() {
        doThrow(new CustomExceptions.PlanLimitExceededException(
                BudgetsPlanGate.FEATURE_FINANCES_INTEGRATION, 0, null, "plano pago"))
                .when(planGate).requireFinancesIntegration(userId);

        assertThatThrownBy(() -> service.updateSettings(
                new UpdateFinanceSettingsRequestDTO(true, "acc-1", UUID.randomUUID())))
                .isInstanceOf(CustomExceptions.PlanLimitExceededException.class);

        verifyNoInteractions(financesClient, repository);
    }

    @Test
    void shouldValidateAccountAndCategoryWhenEnabling() {
        assertThatThrownBy(() -> service.updateSettings(
                new UpdateFinanceSettingsRequestDTO(true, "  ", UUID.randomUUID())))
                .isInstanceOf(CustomExceptions.BadRequestException.class)
                .hasMessageContaining("conta PJ");

        assertThatThrownBy(() -> service.updateSettings(
                new UpdateFinanceSettingsRequestDTO(true, "acc-1", null)))
                .isInstanceOf(CustomExceptions.BadRequestException.class)
                .hasMessageContaining("categoria de entrada");

        verifyNoInteractions(financesClient, repository);
    }

    @Test
    void shouldRejectAccountThatIsNotOwnedPj() {
        when(financesClient.listOwnedAccounts(userId)).thenReturn(List.of(
                new FinanceAccountResult("acc-pf", "Pessoal", "PF", "BRL"),
                new FinanceAccountResult("acc-pj", "Empresa", "PJ", "BRL")));

        assertThatThrownBy(() -> service.updateSettings(
                new UpdateFinanceSettingsRequestDTO(true, "acc-pf", UUID.randomUUID())))
                .isInstanceOf(CustomExceptions.BadRequestException.class)
                .hasMessage("Selecione uma conta PJ própria do Finanças");

        verify(financesClient, never()).listIncomeCategories(any());
        verifyNoInteractions(repository);
    }

    @Test
    void shouldRejectUnknownIncomeCategory() {
        UUID categoryId = UUID.randomUUID();
        when(financesClient.listOwnedAccounts(userId)).thenReturn(List.of(
                new FinanceAccountResult("acc-pj", "Empresa", "PJ", "BRL")));
        when(financesClient.listIncomeCategories(userId)).thenReturn(List.of(
                new IncomeCategoryResult(UUID.randomUUID(), "Outra", "#fff", "other")));

        assertThatThrownBy(() -> service.updateSettings(
                new UpdateFinanceSettingsRequestDTO(true, "acc-pj", categoryId)))
                .isInstanceOf(CustomExceptions.BadRequestException.class)
                .hasMessage("Selecione uma categoria de entrada do Finanças");

        verifyNoInteractions(repository);
    }

    @Test
    void shouldPersistEnabledSettingsAfterValidatingFinances() {
        UUID categoryId = UUID.randomUUID();
        when(financesClient.listOwnedAccounts(userId)).thenReturn(List.of(
                new FinanceAccountResult("acc-pj", "Empresa", "PJ", "BRL")));
        when(financesClient.listIncomeCategories(userId)).thenReturn(List.of(
                new IncomeCategoryResult(categoryId, "Serviços", "#0f0", "services")));
        when(repository.findById(userId)).thenReturn(Optional.empty());
        when(repository.save(any(FinanceSettings.class))).thenAnswer(i -> i.getArgument(0));
        when(planGate.isFinancesIntegrationAllowed(userId)).thenReturn(true);

        FinanceSettingsResponseDTO response = service.updateSettings(
                new UpdateFinanceSettingsRequestDTO(true, " acc-pj ", categoryId));

        ArgumentCaptor<FinanceSettings> captor = ArgumentCaptor.forClass(FinanceSettings.class);
        verify(repository).save(captor.capture());
        FinanceSettings saved = captor.getValue();
        assertThat(saved.getUserId()).isEqualTo(userId);
        assertThat(saved.isSyncEnabled()).isTrue();
        assertThat(saved.getAccountId()).isEqualTo("acc-pj");
        assertThat(saved.getCategoryId()).isEqualTo(categoryId);
        assertThat(response.syncEnabled()).isTrue();
        assertThat(response.planActive()).isTrue();
    }

    @Test
    void shouldAllowDisablingSyncWithoutValidatingFinances() {
        when(repository.findById(userId)).thenReturn(Optional.empty());
        when(repository.save(any(FinanceSettings.class))).thenAnswer(i -> i.getArgument(0));

        FinanceSettingsResponseDTO response = service.updateSettings(
                new UpdateFinanceSettingsRequestDTO(false, null, null));

        assertThat(response.syncEnabled()).isFalse();
        verify(planGate, never()).requireFinancesIntegration(any());
        verifyNoInteractions(financesClient);
    }

    @Test
    void shouldListOnlyOwnedPjAccounts() {
        when(financesClient.listOwnedAccounts(userId)).thenReturn(List.of(
                new FinanceAccountResult("acc-pf", "Pessoal", "PF", "BRL"),
                new FinanceAccountResult("acc-pj", "Empresa", "PJ", "BRL")));

        List<FinanceAccountOptionDTO> accounts = service.listPjAccounts();

        verify(planGate).requireFinancesIntegration(userId);
        assertThat(accounts).containsExactly(
                new FinanceAccountOptionDTO("acc-pj", "Empresa", "BRL"));
    }

    @Test
    void shouldCreatePjAccountWithTrimmedName() {
        when(financesClient.createPjAccount(userId, "Nova PJ")).thenReturn(
                new FinanceAccountResult("acc-new", "Nova PJ", "PJ", "BRL"));

        FinanceAccountOptionDTO created = service.createPjAccount(
                new CreatePjAccountRequestDTO("  Nova PJ  "));

        verify(planGate).requireFinancesIntegration(userId);
        assertThat(created).isEqualTo(new FinanceAccountOptionDTO("acc-new", "Nova PJ", "BRL"));
    }

    @Test
    void shouldListIncomeCategories() {
        UUID categoryId = UUID.randomUUID();
        when(financesClient.listIncomeCategories(userId)).thenReturn(List.of(
                new IncomeCategoryResult(categoryId, "Serviços", "#0f0", "services")));

        List<IncomeCategoryOptionDTO> categories = service.listIncomeCategories();

        verify(planGate).requireFinancesIntegration(userId);
        assertThat(categories).containsExactly(
                new IncomeCategoryOptionDTO(categoryId, "Serviços", "#0f0", "services"));
    }
}
