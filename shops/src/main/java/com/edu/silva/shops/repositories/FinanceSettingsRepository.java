package com.edu.silva.shops.repositories;

import com.edu.silva.shops.domain.entities.FinanceSettings;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface FinanceSettingsRepository extends JpaRepository<FinanceSettings, UUID> {
}
