package com.silva.edu.finances.repositories;

import com.silva.edu.finances.domain.entities.FinanceAccount;
import com.silva.edu.finances.domain.enums.FinancialAccountType;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;
import java.util.List;

public interface FinanceAccountRepository extends JpaRepository<FinanceAccount, String> {
    Optional<FinanceAccount> findByIdAndOwnerId(String id, UUID ownerId);
    List<FinanceAccount> findAllByOwnerId(UUID ownerId);
    /** Contas persistidas do dono por tipo (o dominio nao possui status/exclusao logica de conta). */
    long countByOwnerIdAndType(UUID ownerId, FinancialAccountType type);
}
