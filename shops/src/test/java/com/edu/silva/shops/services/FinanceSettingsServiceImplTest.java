package com.edu.silva.shops.services;

import com.edu.silva.shops.client.ExpenseCategoryResult;
import com.edu.silva.shops.client.FinanceAccountResult;
import com.edu.silva.shops.client.FinancesClient;
import com.edu.silva.shops.domain.dtos.request.UpdateFinanceSettingsRequest;
import com.edu.silva.shops.domain.dtos.response.FinanceSettingsResponseDTO;
import com.edu.silva.shops.domain.entities.FinanceSettings;
import com.edu.silva.shops.infra.config.UserContext;
import com.edu.silva.shops.infra.exceptions.CustomExceptions;
import com.edu.silva.shops.repositories.FinanceSettingsRepository;
import com.edu.silva.shops.services.impl.FinanceSettingsServiceImpl;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FinanceSettingsServiceImplTest {

    @Mock
    private FinanceSettingsRepository repository;
    @Mock
    private FinancesClient financesClient;

    private FinanceSettingsServiceImpl service;
    private UUID userId;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        UserContext.setUser(userId);
        service = new FinanceSettingsServiceImpl(repository, financesClient);
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    void shouldReturnDisabledDefaultsWhenNoSettings() {
        when(repository.findById(userId)).thenReturn(Optional.empty());

        FinanceSettingsResponseDTO settings = service.getSettings();

        assertThat(settings.syncEnabled()).isFalse();
        assertThat(settings.accountId()).isNull();
        assertThat(settings.categoryId()).isNull();
    }

    @Test
    void shouldValidateAndSaveEnabledSettings() {
        UUID categoryId = UUID.randomUUID();
        when(financesClient.listOwnedAccounts(userId))
                .thenReturn(List.of(new FinanceAccountResult("PF-1", "Carteira", "PF", "BRL")));
        when(financesClient.listExpenseCategories(userId))
                .thenReturn(List.of(new ExpenseCategoryResult(categoryId, "Mercado", "#fff", "market")));
        when(repository.findById(userId)).thenReturn(Optional.empty());
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        FinanceSettingsResponseDTO response = service.updateSettings(
                new UpdateFinanceSettingsRequest(true, " PF-1 ", categoryId));

        assertThat(response.syncEnabled()).isTrue();
        assertThat(response.accountId()).isEqualTo("PF-1");
        assertThat(response.categoryId()).isEqualTo(categoryId);
        ArgumentCaptor<FinanceSettings> captor = ArgumentCaptor.forClass(FinanceSettings.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().getUserId()).isEqualTo(userId);
        assertThat(captor.getValue().isSyncEnabled()).isTrue();
    }

    @Test
    void shouldRejectUnknownAccount() {
        UUID categoryId = UUID.randomUUID();
        when(financesClient.listOwnedAccounts(userId)).thenReturn(List.of());

        assertThatThrownBy(() -> service.updateSettings(
                new UpdateFinanceSettingsRequest(true, "missing", categoryId)))
                .isInstanceOf(CustomExceptions.BadRequestException.class)
                .hasMessageContaining("Conta do Finanças inválida");
        verify(repository, never()).save(any());
    }

    @Test
    void shouldRejectIncomeOrUnknownCategory() {
        when(financesClient.listOwnedAccounts(userId))
                .thenReturn(List.of(new FinanceAccountResult("PF-1", "Carteira", "PF", "BRL")));
        when(financesClient.listExpenseCategories(userId)).thenReturn(List.of());

        assertThatThrownBy(() -> service.updateSettings(
                new UpdateFinanceSettingsRequest(true, "PF-1", UUID.randomUUID())))
                .isInstanceOf(CustomExceptions.BadRequestException.class)
                .hasMessageContaining("Categoria de despesa do Finanças inválida");
        verify(repository, never()).save(any());
    }

    @Test
    void shouldRequireAccountAndCategoryWhenEnabling() {
        assertThatThrownBy(() -> service.updateSettings(
                new UpdateFinanceSettingsRequest(true, null, null)))
                .isInstanceOf(CustomExceptions.BadRequestException.class)
                .hasMessageContaining("conta");
        assertThatThrownBy(() -> service.updateSettings(
                new UpdateFinanceSettingsRequest(true, "PF-1", null)))
                .isInstanceOf(CustomExceptions.BadRequestException.class)
                .hasMessageContaining("categoria");
        verify(financesClient, never()).listOwnedAccounts(any());
    }

    @Test
    void shouldAllowDisablingWithoutCallingFinances() {
        when(repository.findById(userId)).thenReturn(Optional.empty());
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        FinanceSettingsResponseDTO response = service.updateSettings(
                new UpdateFinanceSettingsRequest(false, null, null));

        assertThat(response.syncEnabled()).isFalse();
        verify(financesClient, never()).listOwnedAccounts(any());
        verify(repository).save(any());
    }

    @Test
    void shouldMapAccountsAndExpenseCategories() {
        UUID categoryId = UUID.randomUUID();
        when(financesClient.listOwnedAccounts(userId))
                .thenReturn(List.of(new FinanceAccountResult("acc", "Carteira", "PF", "BRL")));
        when(financesClient.listExpenseCategories(userId))
                .thenReturn(List.of(new ExpenseCategoryResult(categoryId, "Mercado", "#123456", "market")));

        assertThat(service.listAccounts())
                .singleElement()
                .satisfies(account -> {
                    assertThat(account.id()).isEqualTo("acc");
                    assertThat(account.name()).isEqualTo("Carteira");
                    assertThat(account.type()).isEqualTo("PF");
                });
        assertThat(service.listCategories())
                .singleElement()
                .satisfies(category -> {
                    assertThat(category.id()).isEqualTo(categoryId);
                    assertThat(category.title()).isEqualTo("Mercado");
                    assertThat(category.color()).isEqualTo("#123456");
                    assertThat(category.defaultKey()).isEqualTo("market");
                });
    }
}
