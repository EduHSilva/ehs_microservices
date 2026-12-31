package com.edu.silva.shops.repositories;

import com.edu.silva.shops.domain.entities.PurchaseList;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PurchaseListRepository extends JpaRepository<PurchaseList, UUID> {

    List<PurchaseList> findAllByUserIdOrderByDateDescCreatedAtDescIdDesc(UUID userId);

    Optional<PurchaseList> findByIdAndUserId(UUID id, UUID userId);

    Optional<PurchaseList> findFirstByUserIdAndDateOrderByIdAsc(UUID userId, LocalDate date);
}
