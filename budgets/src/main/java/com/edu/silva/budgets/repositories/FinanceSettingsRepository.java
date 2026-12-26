package com.edu.silva.budgets.repositories;

import com.edu.silva.budgets.domain.entities.FinanceSettings;
import lombok.NonNull;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface FinanceSettingsRepository extends JpaRepository<@NonNull FinanceSettings, @NonNull UUID> {
}
