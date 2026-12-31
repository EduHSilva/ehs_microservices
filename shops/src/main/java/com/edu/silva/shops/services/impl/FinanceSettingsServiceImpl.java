package com.edu.silva.shops.services.impl;

import com.edu.silva.shops.client.ExpenseCategoryResult;
import com.edu.silva.shops.client.FinanceAccountResult;
import com.edu.silva.shops.domain.dtos.request.UpdateFinanceSettingsRequest;
import com.edu.silva.shops.domain.dtos.response.ExpenseCategoryOptionDTO;
import com.edu.silva.shops.domain.dtos.response.FinanceAccountOptionDTO;
import com.edu.silva.shops.domain.dtos.response.FinanceSettingsResponseDTO;
import com.edu.silva.shops.domain.entities.FinanceSettings;
import com.edu.silva.shops.infra.config.UserContext;
import com.edu.silva.shops.infra.exceptions.CustomExceptions;
import com.edu.silva.shops.repositories.FinanceSettingsRepository;
import com.edu.silva.shops.services.FinanceSettingsService;
import com.edu.silva.shops.services.ShopMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class FinanceSettingsServiceImpl implements FinanceSettingsService {

    private final FinanceSettingsRepository financeSettingsRepository;
    private final com.edu.silva.shops.client.FinancesClient financesClient;

    @Override
    @Transactional(readOnly = true)
    public FinanceSettingsResponseDTO getSettings() {
        UUID userId = UserContext.getUser();
        return financeSettingsRepository.findById(userId)
                .map(ShopMapper::financeSettings)
                .orElseGet(() -> new FinanceSettingsResponseDTO(false, null, null));
    }

    @Override
    @Transactional
    public FinanceSettingsResponseDTO updateSettings(UpdateFinanceSettingsRequest request) {
        UUID userId = UserContext.getUser();
        boolean enabled = Boolean.TRUE.equals(request.syncEnabled());
        String accountId = trimToNull(request.accountId());
        UUID categoryId = request.categoryId();

        if (enabled) {
            if (accountId == null) {
                throw new CustomExceptions.BadRequestException("Selecione a conta do Finanças");
            }
            if (categoryId == null) {
                throw new CustomExceptions.BadRequestException("Selecione a categoria de despesa do Finanças");
            }
            validateAccount(userId, accountId);
            validateCategory(userId, categoryId);
        }

        FinanceSettings settings = financeSettingsRepository.findById(userId)
                .orElseGet(() -> {
                    FinanceSettings created = new FinanceSettings();
                    created.setUserId(userId);
                    return created;
                });
        settings.setSyncEnabled(enabled);
        settings.setAccountId(accountId);
        settings.setCategoryId(categoryId);
        financeSettingsRepository.save(settings);
        return new FinanceSettingsResponseDTO(enabled, accountId, categoryId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<FinanceAccountOptionDTO> listAccounts() {
        UUID userId = UserContext.getUser();
        return financesClient.listOwnedAccounts(userId).stream()
                .map(this::toAccountOption)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ExpenseCategoryOptionDTO> listCategories() {
        UUID userId = UserContext.getUser();
        return financesClient.listExpenseCategories(userId).stream()
                .map(this::toCategoryOption)
                .toList();
    }

    private void validateAccount(UUID userId, String accountId) {
        boolean exists = financesClient.listOwnedAccounts(userId).stream()
                .anyMatch(account -> accountId.equals(account.id()));
        if (!exists) {
            throw new CustomExceptions.BadRequestException("Conta do Finanças inválida");
        }
    }

    private void validateCategory(UUID userId, UUID categoryId) {
        boolean exists = financesClient.listExpenseCategories(userId).stream()
                .anyMatch(category -> categoryId.equals(category.id()));
        if (!exists) {
            throw new CustomExceptions.BadRequestException("Categoria de despesa do Finanças inválida");
        }
    }

    private FinanceAccountOptionDTO toAccountOption(FinanceAccountResult account) {
        return new FinanceAccountOptionDTO(account.id(), account.name(), account.type(), account.currency());
    }

    private ExpenseCategoryOptionDTO toCategoryOption(ExpenseCategoryResult category) {
        return new ExpenseCategoryOptionDTO(
                category.id(), category.title(), category.color(), category.defaultKey());
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
