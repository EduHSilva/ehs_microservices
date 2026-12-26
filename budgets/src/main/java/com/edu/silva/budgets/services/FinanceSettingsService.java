package com.edu.silva.budgets.services;

import com.edu.silva.budgets.domain.dtos.requests.CreatePjAccountRequestDTO;
import com.edu.silva.budgets.domain.dtos.requests.UpdateFinanceSettingsRequestDTO;
import com.edu.silva.budgets.domain.dtos.responses.FinanceAccountOptionDTO;
import com.edu.silva.budgets.domain.dtos.responses.FinanceSettingsResponseDTO;
import com.edu.silva.budgets.domain.dtos.responses.IncomeCategoryOptionDTO;

import java.util.List;

public interface FinanceSettingsService {
    FinanceSettingsResponseDTO getSettings();

    FinanceSettingsResponseDTO updateSettings(UpdateFinanceSettingsRequestDTO request);

    List<FinanceAccountOptionDTO> listPjAccounts();

    FinanceAccountOptionDTO createPjAccount(CreatePjAccountRequestDTO request);

    List<IncomeCategoryOptionDTO> listIncomeCategories();
}
