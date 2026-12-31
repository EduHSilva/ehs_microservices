package com.silva.edu.finances.repositories;

import com.silva.edu.finances.domain.entities.Category;
import com.silva.edu.finances.domain.enums.CategoryClassification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.Optional;

public interface CategoryRepository extends JpaRepository<Category, UUID> {
    String ACTIVE = "c.status <> com.silva.edu.finances.domain.enums.CategoryStatus.DELETED";
    @Query("select c from Category c where c.id = :id and c.userId = :userId and " + ACTIVE)
    Optional<Category> findByIdAndUserId(@Param("id") UUID id, @Param("userId") UUID userId);
    @Query("select c from Category c where c.userId = :userId and " + ACTIVE)
    Page<Category> findAllByUserId(@Param("userId") UUID userId, Pageable pageable);
    @Query("select c from Category c where c.userId in :userIds and " + ACTIVE)
    Page<Category> findAllByUserIdIn(@Param("userIds") Collection<UUID> userIds, Pageable pageable);
    @Query("select c from Category c where c.userId = :userId and c.income = true and " + ACTIVE + " order by c.title asc")
    List<Category> findAllByUserIdAndIncomeTrueOrderByTitleAsc(@Param("userId") UUID userId);
    @Query("select c from Category c where c.userId = :userId and c.income = false and " + ACTIVE + " order by c.title asc")
    List<Category> findAllByUserIdAndIncomeFalseOrderByTitleAsc(@Param("userId") UUID userId);
    @Query("select c from Category c where c.userId = :userId and c.classification = :classification and c.income = false and " + ACTIVE)
    Optional<Category> findFirstByUserIdAndClassification(@Param("userId") UUID userId,
                                                         @Param("classification") CategoryClassification classification);

    @Query(value = "select id, title, income, status, default_key from category where user_id = :userId", nativeQuery = true)
    List<Object[]> findSeedStateByUserId(@Param("userId") UUID userId);
}
