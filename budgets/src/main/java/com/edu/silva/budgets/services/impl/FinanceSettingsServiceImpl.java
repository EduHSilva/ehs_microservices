package com.edu.silva.budgets.services.impl;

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
import com.edu.silva.budgets.services.FinanceSettingsService;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
public class FinanceSettingsServiceImpl implements FinanceSettingsService {

    private static final String TYPE_PJ = "PJ";

    private final FinanceSettingsRepository repository;
    private final FinancesClient financesClient;
    private final BudgetsPlanGate planGate;

    public FinanceSettingsServiceImpl(
            FinanceSettingsRepository repository,
            FinancesClient financesClient,
            BudgetsPlanGate planGate
    ) {
        this.repository = repository;
        this.financesClient = financesClient;
        this.planGate = planGate;
    }

    @Override
    public FinanceSettingsResponseDTO getSettings() {
        UUID userId = currentUserId();
        FinanceSettings settings = repository.findById(userId).orElse(null);
        return toResponse(settings, planGate.isFinancesIntegrationAllowed(userId));
    }

    @Override
    public FinanceSettingsResponseDTO updateSettings(UpdateFinanceSettingsRequestDTO request) {
        if (request == null || request.syncEnabled() == null) {
            throw new CustomExceptions.BadRequestException("syncEnabled é obrigatório");
        }
        UUID userId = currentUserId();
        String accountId = trimToNull(request.accountId());
        UUID categoryId = request.categoryId();

        if (request.syncEnabled()) {
            planGate.requireFinancesIntegration(userId);
            if (accountId == null) {
                throw new CustomExceptions.BadRequestException(
                        "Selecione uma conta PJ do Finanças para ativar a sincronização");
            }
            if (categoryId == null) {
                throw new CustomExceptions.BadRequestException(
                        "Selecione uma categoria de entrada do Finanças para ativar a sincronização");
            }

            boolean accountValid = financesClient.listOwnedAccounts(userId).stream()
                    .anyMatch(account -> isPj(account) && accountId.equals(account.id()));
            if (!accountValid) {
                throw new CustomExceptions.BadRequestException(
                        "Selecione uma conta PJ própria do Finanças");
            }

            boolean categoryValid = financesClient.listIncomeCategories(userId).stream()
                    .anyMatch(category -> categoryId.equals(category.id()));
            if (!categoryValid) {
                throw new CustomExceptions.BadRequestException(
                        "Selecione uma categoria de entrada do Finanças");
            }
        }

        FinanceSettings settings = repository.findById(userId).orElseGet(() -> {
            FinanceSettings created = new FinanceSettings();
            created.setUserId(userId);
            return created;
        });
        settings.setSyncEnabled(request.syncEnabled());
        settings.setAccountId(accountId);
        settings.setCategoryId(categoryId);
        FinanceSettings saved = repository.save(settings);

        return toResponse(saved, planGate.isFinancesIntegrationAllowed(userId));
    }

    @Override
    public List<FinanceAccountOptionDTO> listPjAccounts() {
        UUID userId = currentUserId();
        planGate.requireFinancesIntegration(userId);
        return financesClient.listOwnedAccounts(userId).stream()
                .filter(FinanceSettingsServiceImpl::isPj)
                .map(account -> new FinanceAccountOptionDTO(
                        account.id(), account.name(), account.currency()))
                .toList();
    }

    @Override
    public FinanceAccountOptionDTO createPjAccount(CreatePjAccountRequestDTO request) {
        UUID userId = currentUserId();
        planGate.requireFinancesIntegration(userId);
        String name = request == null ? null : trimToNull(request.name());
        if (name == null) {
            throw new CustomExceptions.BadRequestException("Informe o nome da conta PJ");
        }
        FinanceAccountResult created = financesClient.createPjAccount(userId, name);
        return new FinanceAccountOptionDTO(created.id(), created.name(), created.currency());
    }

    @Override
    public List<IncomeCategoryOptionDTO> listIncomeCategories() {
        UUID userId = currentUserId();
        planGate.requireFinancesIntegration(userId);
        return financesClient.listIncomeCategories(userId).stream()
                .map(FinanceSettingsServiceImpl::toCategoryOption)
                .toList();
    }

    private FinanceSettingsResponseDTO toResponse(FinanceSettings settings, boolean planActive) {
        if (settings == null) {
            return new FinanceSettingsResponseDTO(false, null, null, planActive);
        }
        return new FinanceSettingsResponseDTO(
                settings.isSyncEnabled(),
                settings.getAccountId(),
                settings.getCategoryId(),
                planActive
        );
    }

    private static IncomeCategoryOptionDTO toCategoryOption(IncomeCategoryResult category) {
        return new IncomeCategoryOptionDTO(
                category.id(), category.title(), category.color(), category.defaultKey());
    }

    private static boolean isPj(FinanceAccountResult account) {
        return account != null && account.type() != null
                && TYPE_PJ.equalsIgnoreCase(account.type().trim());
    }

    private UUID currentUserId() {
        UUID userId = UserContext.getUser();
        if (userId == null) {
            throw new IllegalStateException("User context is missing");
        }
        return userId;
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
