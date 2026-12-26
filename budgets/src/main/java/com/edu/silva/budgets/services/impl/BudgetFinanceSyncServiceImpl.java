package com.edu.silva.budgets.services.impl;

import com.edu.silva.budgets.client.CreateIncomeCommand;
import com.edu.silva.budgets.client.FinancesClient;
import com.edu.silva.budgets.client.IncomeTransactionResult;
import com.edu.silva.budgets.domain.dtos.responses.BudgetResponseDTO;
import com.edu.silva.budgets.domain.entities.Budget;
import com.edu.silva.budgets.domain.entities.FinanceSettings;
import com.edu.silva.budgets.domain.enums.FinanceSyncStatus;
import com.edu.silva.budgets.domain.enums.PaymentStatus;
import com.edu.silva.budgets.infra.config.TenantFilter;
import com.edu.silva.budgets.infra.config.UserContext;
import com.edu.silva.budgets.infra.exceptions.CustomExceptions;
import com.edu.silva.budgets.infra.plan.BudgetsPlanGate;
import com.edu.silva.budgets.repositories.BudgetRepository;
import com.edu.silva.budgets.repositories.FinanceSettingsRepository;
import com.edu.silva.budgets.services.BudgetFinanceSyncService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

@Service
public class BudgetFinanceSyncServiceImpl implements BudgetFinanceSyncService {

    private static final ZoneId FINANCE_ZONE = ZoneId.of("America/Sao_Paulo");
    private static final int MAX_TITLE_LENGTH = 255;
    private static final int MAX_ERROR_LENGTH = 500;
    private static final String DEFAULT_ERROR = "Falha ao sincronizar com o Finanças";

    private final BudgetRepository budgetRepository;
    private final FinanceSettingsRepository financeSettingsRepository;
    private final FinancesClient financesClient;
    private final BudgetsPlanGate planGate;
    private final TenantFilter tenantFilter;

    public BudgetFinanceSyncServiceImpl(
            BudgetRepository budgetRepository,
            FinanceSettingsRepository financeSettingsRepository,
            FinancesClient financesClient,
            BudgetsPlanGate planGate,
            TenantFilter tenantFilter
    ) {
        this.budgetRepository = budgetRepository;
        this.financeSettingsRepository = financeSettingsRepository;
        this.financesClient = financesClient;
        this.planGate = planGate;
        this.tenantFilter = tenantFilter;
    }

    @Override
    @Transactional
    public void syncIfEligible(Budget budget) {
        if (budget == null || budget.getId() == null || budget.getUserId() == null) {
            return;
        }
        if (budget.getPaymentStatus() != PaymentStatus.PAID) {
            return;
        }
        if (budget.getFinanceSyncStatus() == FinanceSyncStatus.SYNCED) {
            return;
        }

        FinanceSettings settings = financeSettingsRepository.findById(budget.getUserId()).orElse(null);
        if (settings == null || !settings.isSyncEnabled()
                || !planGate.isFinancesIntegrationAllowed(budget.getUserId())) {
            markSkipped(budget);
            return;
        }
        if (!hasText(settings.getAccountId()) || settings.getCategoryId() == null) {
            markFailed(budget, "Configuração da integração com o Finanças incompleta");
            return;
        }

        syncAndSave(budget, settings);
    }

    @Override
    @Transactional
    public BudgetResponseDTO retrySync(UUID budgetId) {
        tenantFilter.apply();
        UUID userId = UserContext.getUser();
        if (userId == null) {
            throw new IllegalStateException("User context is missing");
        }

        Budget budget = budgetRepository.findByIdAndUserId(budgetId, userId)
                .orElseThrow(() -> new CustomExceptions.EntityNotFoundException(
                        Budget.class.getSimpleName(), budgetId));

        if (budget.getPaymentStatus() != PaymentStatus.PAID) {
            throw new CustomExceptions.ConflictException(
                    "Somente orçamentos pagos podem ser sincronizados com o Finanças");
        }
        if (budget.getFinanceSyncStatus() == FinanceSyncStatus.SYNCED) {
            return new BudgetResponseDTO(budget);
        }

        planGate.requireFinancesIntegration(userId);

        FinanceSettings settings = financeSettingsRepository.findById(userId)
                .orElseThrow(() -> new CustomExceptions.ConflictException(
                        "Ative a integração com o Finanças nas configurações"));
        if (!settings.isSyncEnabled()) {
            throw new CustomExceptions.ConflictException(
                    "Ative a integração com o Finanças nas configurações");
        }
        if (!hasText(settings.getAccountId()) || settings.getCategoryId() == null) {
            throw new CustomExceptions.ConflictException(
                    "Selecione a conta PJ e a categoria de entrada do Finanças");
        }

        syncAndSave(budget, settings);
        return new BudgetResponseDTO(budget);
    }

    private void syncAndSave(Budget budget, FinanceSettings settings) {
        Long baseCents = budget.getPaymentBaseAmountCents() != null
                ? budget.getPaymentBaseAmountCents()
                : budget.getPaymentAmountCents();
        if (baseCents == null || baseCents <= 0) {
            markFailed(budget, "Valor pago indisponível para sincronização");
            return;
        }

        try {
            IncomeTransactionResult result = financesClient.createIncome(
                    budget.getUserId(),
                    new CreateIncomeCommand(
                            settings.getAccountId(),
                            settings.getCategoryId(),
                            BigDecimal.valueOf(baseCents, 2),
                            buildTitle(budget),
                            executionDate(budget),
                            budget.getId().toString()
                    )
            );
            budget.setFinanceSyncStatus(FinanceSyncStatus.SYNCED);
            budget.setFinanceTransactionId(result.transactionId());
            budget.setFinanceSyncedAt(Instant.now());
            budget.setFinanceSyncError(null);
            budgetRepository.save(budget);
        } catch (RuntimeException ex) {
            markFailed(budget, errorMessage(ex));
        }
    }

    private void markSkipped(Budget budget) {
        budget.setFinanceSyncStatus(FinanceSyncStatus.SKIPPED);
        budget.setFinanceSyncError(null);
        budgetRepository.save(budget);
    }

    private void markFailed(Budget budget, String message) {
        budget.setFinanceSyncStatus(FinanceSyncStatus.FAILED);
        budget.setFinanceSyncError(truncate(message, MAX_ERROR_LENGTH));
        budget.setFinanceSyncedAt(null);
        budgetRepository.save(budget);
    }

    private String errorMessage(RuntimeException ex) {
        if (ex instanceof CustomExceptions.FinanceIntegrationException && hasText(ex.getMessage())) {
            return ex.getMessage();
        }
        return DEFAULT_ERROR;
    }

    private String buildTitle(Budget budget) {
        StringBuilder title = new StringBuilder("Orçamento");
        if (hasText(budget.getTitle())) {
            title.append(' ').append(budget.getTitle().trim());
        }
        if (budget.getClient() != null && hasText(budget.getClient().getName())) {
            title.append(" - ").append(budget.getClient().getName().trim());
        }
        return truncate(title.toString(), MAX_TITLE_LENGTH);
    }

    private LocalDate executionDate(Budget budget) {
        Instant reference = budget.getPaidAt() != null ? budget.getPaidAt() : Instant.now();
        return LocalDate.ofInstant(reference, FINANCE_ZONE);
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
