package com.edu.silva.shops.repositories;

import com.edu.silva.shops.domain.entities.PurchaseItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PurchaseItemRepository extends JpaRepository<PurchaseItem, UUID> {

    @Query("select pi from PurchaseItem pi join fetch pi.product "
            + "where pi.list.id = :listId and pi.userId = :userId "
            + "order by lower(pi.product.name) asc, pi.product.name asc, pi.id asc")
    List<PurchaseItem> findAllByListAndUserOrdered(@Param("listId") UUID listId, @Param("userId") UUID userId);

    @Query("select pi from PurchaseItem pi join fetch pi.product join fetch pi.list "
            + "where pi.id = :id and pi.list.id = :listId and pi.userId = :userId")
    Optional<PurchaseItem> findByIdAndListAndUser(
            @Param("id") UUID id, @Param("listId") UUID listId, @Param("userId") UUID userId);

    @Query("select pi from PurchaseItem pi join fetch pi.product join fetch pi.list "
            + "where pi.userId = :userId "
            + "order by pi.purchasedAt desc, pi.createdAt desc, pi.id desc")
    List<PurchaseItem> findAllByUserForStats(@Param("userId") UUID userId);

    @Query("select pi from PurchaseItem pi join fetch pi.product join fetch pi.list l "
            + "where pi.product.id = :productId and pi.userId = :userId "
            + "order by pi.purchasedAt desc, pi.createdAt desc, pi.id desc")
    List<PurchaseItem> findHistoryByProduct(
            @Param("productId") UUID productId, @Param("userId") UUID userId);

    @Query("select pi.list.id, count(pi.id), sum(pi.quantity * pi.unitPrice) "
            + "from PurchaseItem pi where pi.userId = :userId group by pi.list.id")
    List<Object[]> summarizeLists(@Param("userId") UUID userId);

    @Query("select count(pi.id) from PurchaseItem pi where pi.list.id = :listId and pi.userId = :userId")
    long countByListAndUser(@Param("listId") UUID listId, @Param("userId") UUID userId);

    @Query("select sum(pi.quantity * pi.unitPrice) from PurchaseItem pi "
            + "where pi.list.id = :listId and pi.userId = :userId")
    BigDecimal sumTotalByList(@Param("listId") UUID listId, @Param("userId") UUID userId);

    @Modifying(flushAutomatically = true)
    @Query("delete from PurchaseItem pi where pi.list.id = :listId and pi.userId = :userId")
    void deleteAllByListAndUser(@Param("listId") UUID listId, @Param("userId") UUID userId);
}
