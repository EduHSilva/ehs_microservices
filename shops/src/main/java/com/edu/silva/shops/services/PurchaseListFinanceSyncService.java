package com.edu.silva.shops.services;

import com.edu.silva.shops.client.ExpenseTransactionResult;
import com.edu.silva.shops.client.FinancesClient;
import com.edu.silva.shops.client.UpsertExpenseCommand;
import com.edu.silva.shops.domain.entities.FinanceSettings;
import com.edu.silva.shops.domain.entities.PurchaseList;
import com.edu.silva.shops.domain.enums.FinanceSyncStatus;
import com.edu.silva.shops.repositories.FinanceSettingsRepository;
import com.edu.silva.shops.repositories.PurchaseItemRepository;
import com.edu.silva.shops.repositories.PurchaseListRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class PurchaseListFinanceSyncService {

    static final String IMPORT_SOURCE = "SHOPS";
    private static final int ERROR_MAX_LENGTH = 500;

    private final FinancesClient financesClient;
    private final FinanceSettingsRepository financeSettingsRepository;
    private final PurchaseItemRepository purchaseItemRepository;
    private final PurchaseListRepository purchaseListRepository;

    @Transactional
    public void syncList(PurchaseList list, UUID userId) {
        BigDecimal total = totalOf(list);
        if (total.signum() <= 0) {
            cleanupZeroTotal(list);
            return;
        }

        FinanceSettings settings = financeSettingsRepository.findById(userId).orElse(null);
        if (settings == null || !settings.isSyncEnabled()) {
            markSkipped(list);
            return;
        }

        String targetAccount = trimToNull(settings.getAccountId());
        UUID categoryId = settings.getCategoryId();
        if (targetAccount == null || categoryId == null) {
            markFailed(list, "Configuração da integração com o Finanças incompleta");
            return;
        }

        try {
            String currentAccount = trimToNull(list.getFinanceAccountId());
            if (currentAccount != null && !currentAccount.equals(targetAccount)) {
                financesClient.deleteExpense(userId, currentAccount, importKey(list));
                list.setFinanceTransactionId(null);
            }
            list.setFinanceAccountId(targetAccount);
            String title = list.getTitle() == null || list.getTitle().isBlank()
                    ? "Compra"
                    : list.getTitle().trim();
            if (title.length() > 255) {
                title = title.substring(0, 255);
            }
            ExpenseTransactionResult result = financesClient.upsertExpense(userId, new UpsertExpenseCommand(
                    targetAccount,
                    categoryId,
                    total,
                    title,
                    list.getDate(),
                    importKey(list),
                    IMPORT_SOURCE));
            list.setFinanceTransactionId(result.transactionId());
            list.setFinanceSyncStatus(FinanceSyncStatus.SYNCED);
            list.setFinanceSyncError(null);
            list.setFinanceSyncedAt(Instant.now());
        } catch (RuntimeException e) {
            markFailed(list, failureMessage(e, "Falha na integração com o Finanças"));
            return;
        }
        purchaseListRepository.save(list);
    }

    public String importKey(PurchaseList list) {
        return "shops-list-" + list.getId();
    }

    private void cleanupZeroTotal(PurchaseList list) {
        String account = trimToNull(list.getFinanceAccountId());
        try {
            if (account != null) {
                financesClient.deleteExpense(list.getUserId(), account, importKey(list));
            }
            list.setFinanceTransactionId(null);
            list.setFinanceAccountId(null);
            list.setFinanceSyncStatus(FinanceSyncStatus.NONE);
            list.setFinanceSyncError(null);
            list.setFinanceSyncedAt(null);
        } catch (RuntimeException e) {
            markFailed(list, failureMessage(e, "Falha ao remover despesa do Finanças"));
            return;
        }
        purchaseListRepository.save(list);
    }

    private void markSkipped(PurchaseList list) {
        list.setFinanceSyncStatus(FinanceSyncStatus.SKIPPED);
        list.setFinanceSyncError(null);
        purchaseListRepository.save(list);
    }

    private void markFailed(PurchaseList list, String message) {
        list.setFinanceSyncStatus(FinanceSyncStatus.FAILED);
        list.setFinanceSyncError(truncate(message));
        purchaseListRepository.save(list);
    }

    private BigDecimal totalOf(PurchaseList list) {
        BigDecimal total = purchaseItemRepository.sumTotalByList(list.getId(), list.getUserId());
        return (total == null ? BigDecimal.ZERO : total).setScale(2, RoundingMode.HALF_UP);
    }

    private String failureMessage(RuntimeException e, String fallback) {
        String message = e.getMessage();
        return message == null || message.isBlank() ? fallback : message;
    }

    private String truncate(String message) {
        if (message == null) {
            return null;
        }
        return message.length() <= ERROR_MAX_LENGTH ? message : message.substring(0, ERROR_MAX_LENGTH);
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
