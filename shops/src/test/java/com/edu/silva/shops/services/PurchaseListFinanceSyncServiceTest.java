package com.edu.silva.shops.services;

import com.edu.silva.shops.client.ExpenseTransactionResult;
import com.edu.silva.shops.client.FinancesClient;
import com.edu.silva.shops.client.UpsertExpenseCommand;
import com.edu.silva.shops.domain.entities.FinanceSettings;
import com.edu.silva.shops.domain.entities.PurchaseList;
import com.edu.silva.shops.domain.enums.FinanceSyncStatus;
import com.edu.silva.shops.infra.exceptions.CustomExceptions;
import com.edu.silva.shops.repositories.FinanceSettingsRepository;
import com.edu.silva.shops.repositories.PurchaseItemRepository;
import com.edu.silva.shops.repositories.PurchaseListRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PurchaseListFinanceSyncServiceTest {

    @Mock
    private FinancesClient financesClient;
    @Mock
    private FinanceSettingsRepository financeSettingsRepository;
    @Mock
    private PurchaseItemRepository purchaseItemRepository;
    @Mock
    private PurchaseListRepository purchaseListRepository;

    private PurchaseListFinanceSyncService service;
    private UUID userId;
    private PurchaseList list;
    private FinanceSettings settings;

    @BeforeEach
    void setUp() {
        service = new PurchaseListFinanceSyncService(
                financesClient, financeSettingsRepository, purchaseItemRepository, purchaseListRepository);
        userId = UUID.randomUUID();
        list = new PurchaseList();
        list.setId(UUID.randomUUID());
        list.setUserId(userId);
        list.setTitle("Compra 05/03/2026");
        list.setDate(LocalDate.of(2026, 3, 5));
        settings = new FinanceSettings();
        settings.setUserId(userId);
        settings.setSyncEnabled(true);
        settings.setAccountId("PF-account");
        settings.setCategoryId(UUID.randomUUID());
    }

    @Test
    void shouldCreateExpenseForListTotal() {
        when(purchaseItemRepository.sumTotalByList(list.getId(), userId)).thenReturn(new BigDecimal("25.50"));
        when(financeSettingsRepository.findById(userId)).thenReturn(Optional.of(settings));
        UUID txId = UUID.randomUUID();
        when(financesClient.upsertExpense(eq(userId), any()))
                .thenReturn(new ExpenseTransactionResult(txId, true));

        service.syncList(list, userId);

        ArgumentCaptor<UpsertExpenseCommand> captor = ArgumentCaptor.forClass(UpsertExpenseCommand.class);
        verify(financesClient).upsertExpense(eq(userId), captor.capture());
        UpsertExpenseCommand command = captor.getValue();
        assertThat(command.accountId()).isEqualTo("PF-account");
        assertThat(command.categoryId()).isEqualTo(settings.getCategoryId());
        assertThat(command.value()).isEqualByComparingTo("25.50");
        assertThat(command.title()).isEqualTo("Compra 05/03/2026");
        assertThat(command.executionDate()).isEqualTo(LocalDate.of(2026, 3, 5));
        assertThat(command.importKey()).isEqualTo("shops-list-" + list.getId());
        assertThat(command.importSource()).isEqualTo("SHOPS");

        assertThat(list.getFinanceSyncStatus()).isEqualTo(FinanceSyncStatus.SYNCED);
        assertThat(list.getFinanceTransactionId()).isEqualTo(txId);
        assertThat(list.getFinanceAccountId()).isEqualTo("PF-account");
        assertThat(list.getFinanceSyncedAt()).isNotNull();
        assertThat(list.getFinanceSyncError()).isNull();
        verify(purchaseListRepository).save(list);
    }

    @Test
    void shouldSkipWhenSettingsMissing() {
        when(purchaseItemRepository.sumTotalByList(list.getId(), userId)).thenReturn(new BigDecimal("10.00"));
        when(financeSettingsRepository.findById(userId)).thenReturn(Optional.empty());

        service.syncList(list, userId);

        assertThat(list.getFinanceSyncStatus()).isEqualTo(FinanceSyncStatus.SKIPPED);
        verify(financesClient, never()).upsertExpense(any(), any());
        verify(purchaseListRepository).save(list);
    }

    @Test
    void shouldSkipWhenIntegrationDisabled() {
        settings.setSyncEnabled(false);
        when(purchaseItemRepository.sumTotalByList(list.getId(), userId)).thenReturn(new BigDecimal("10.00"));
        when(financeSettingsRepository.findById(userId)).thenReturn(Optional.of(settings));

        service.syncList(list, userId);

        assertThat(list.getFinanceSyncStatus()).isEqualTo(FinanceSyncStatus.SKIPPED);
        verify(financesClient, never()).upsertExpense(any(), any());
    }

    @Test
    void shouldFailWhenSettingsIncomplete() {
        settings.setCategoryId(null);
        when(purchaseItemRepository.sumTotalByList(list.getId(), userId)).thenReturn(new BigDecimal("10.00"));
        when(financeSettingsRepository.findById(userId)).thenReturn(Optional.of(settings));

        service.syncList(list, userId);

        assertThat(list.getFinanceSyncStatus()).isEqualTo(FinanceSyncStatus.FAILED);
        assertThat(list.getFinanceSyncError()).contains("incompleta");
        verify(financesClient, never()).upsertExpense(any(), any());
    }

    @Test
    void shouldStoreFailureMessageWhenFinancesFails() {
        when(purchaseItemRepository.sumTotalByList(list.getId(), userId)).thenReturn(new BigDecimal("10.00"));
        when(financeSettingsRepository.findById(userId)).thenReturn(Optional.of(settings));
        when(financesClient.upsertExpense(eq(userId), any()))
                .thenThrow(new CustomExceptions.FinanceIntegrationException(503, "Serviço financeiro indisponível"));

        service.syncList(list, userId);

        assertThat(list.getFinanceSyncStatus()).isEqualTo(FinanceSyncStatus.FAILED);
        assertThat(list.getFinanceSyncError()).isEqualTo("Serviço financeiro indisponível");
        assertThat(list.getFinanceAccountId()).isEqualTo("PF-account");
        verify(purchaseListRepository).save(list);
    }

    @Test
    void shouldDeleteOldExpenseWhenAccountChanges() {
        list.setFinanceAccountId("old-account");
        list.setFinanceTransactionId(UUID.randomUUID());
        when(purchaseItemRepository.sumTotalByList(list.getId(), userId)).thenReturn(new BigDecimal("15.00"));
        when(financeSettingsRepository.findById(userId)).thenReturn(Optional.of(settings));
        UUID newTx = UUID.randomUUID();
        when(financesClient.upsertExpense(eq(userId), any()))
                .thenReturn(new ExpenseTransactionResult(newTx, true));

        service.syncList(list, userId);

        verify(financesClient).deleteExpense(userId, "old-account", "shops-list-" + list.getId());
        verify(financesClient).upsertExpense(eq(userId), any());
        assertThat(list.getFinanceAccountId()).isEqualTo("PF-account");
        assertThat(list.getFinanceTransactionId()).isEqualTo(newTx);
        assertThat(list.getFinanceSyncStatus()).isEqualTo(FinanceSyncStatus.SYNCED);
    }

    @Test
    void shouldRemoveExpenseWhenTotalBecomesZero() {
        list.setFinanceAccountId("PF-account");
        list.setFinanceTransactionId(UUID.randomUUID());
        list.setFinanceSyncStatus(FinanceSyncStatus.SYNCED);
        list.setFinanceSyncedAt(java.time.Instant.now());
        when(purchaseItemRepository.sumTotalByList(list.getId(), userId)).thenReturn(BigDecimal.ZERO);
        when(financesClient.deleteExpense(userId, "PF-account", "shops-list-" + list.getId()))
                .thenReturn(true);

        service.syncList(list, userId);

        verify(financesClient).deleteExpense(userId, "PF-account", "shops-list-" + list.getId());
        assertThat(list.getFinanceSyncStatus()).isEqualTo(FinanceSyncStatus.NONE);
        assertThat(list.getFinanceAccountId()).isNull();
        assertThat(list.getFinanceTransactionId()).isNull();
        assertThat(list.getFinanceSyncedAt()).isNull();
        verify(purchaseListRepository).save(list);
    }

    @Test
    void shouldFailCleanupWhenFinancesUnavailable() {
        list.setFinanceAccountId("PF-account");
        list.setFinanceTransactionId(UUID.randomUUID());
        list.setFinanceSyncStatus(FinanceSyncStatus.SYNCED);
        when(purchaseItemRepository.sumTotalByList(list.getId(), userId)).thenReturn(BigDecimal.ZERO);
        when(financesClient.deleteExpense(userId, "PF-account", "shops-list-" + list.getId()))
                .thenThrow(new CustomExceptions.FinanceIntegrationException(503, "Serviço financeiro indisponível"));

        service.syncList(list, userId);

        assertThat(list.getFinanceSyncStatus()).isEqualTo(FinanceSyncStatus.FAILED);
        assertThat(list.getFinanceAccountId()).isEqualTo("PF-account");
        assertThat(list.getFinanceSyncError()).isEqualTo("Serviço financeiro indisponível");
    }
}
