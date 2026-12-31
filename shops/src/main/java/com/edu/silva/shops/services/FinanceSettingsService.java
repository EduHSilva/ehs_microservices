package com.edu.silva.shops.services;

import com.edu.silva.shops.domain.dtos.request.UpdateFinanceSettingsRequest;
import com.edu.silva.shops.domain.dtos.response.ExpenseCategoryOptionDTO;
import com.edu.silva.shops.domain.dtos.response.FinanceAccountOptionDTO;
import com.edu.silva.shops.domain.dtos.response.FinanceSettingsResponseDTO;

import java.util.List;

public interface FinanceSettingsService {

    FinanceSettingsResponseDTO getSettings();

    FinanceSettingsResponseDTO updateSettings(UpdateFinanceSettingsRequest request);

    List<FinanceAccountOptionDTO> listAccounts();

    List<ExpenseCategoryOptionDTO> listCategories();
}
