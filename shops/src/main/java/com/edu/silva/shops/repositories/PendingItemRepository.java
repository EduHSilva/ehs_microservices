package com.edu.silva.shops.repositories;

import com.edu.silva.shops.domain.entities.PendingItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PendingItemRepository extends JpaRepository<PendingItem, UUID> {

    @Query("select pi from PendingItem pi join fetch pi.product "
            + "where pi.userId = :userId "
            + "order by lower(pi.product.name) asc, pi.product.name asc, pi.id asc")
    List<PendingItem> findAllByUserIdOrdered(@Param("userId") UUID userId);

    @Query("select pi from PendingItem pi join fetch pi.product "
            + "where pi.id = :id and pi.userId = :userId")
    Optional<PendingItem> findByIdAndUserId(@Param("id") UUID id, @Param("userId") UUID userId);
}
