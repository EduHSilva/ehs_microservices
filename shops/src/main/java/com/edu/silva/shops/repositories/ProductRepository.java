package com.edu.silva.shops.repositories;

import com.edu.silva.shops.domain.entities.Product;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProductRepository extends JpaRepository<Product, UUID> {

    @Query("select p from Product p where p.userId = :userId order by lower(p.name) asc, p.id asc")
    List<Product> findAllByUserIdOrdered(@Param("userId") UUID userId);

    Optional<Product> findByIdAndUserId(UUID id, UUID userId);

    Optional<Product> findFirstByUserIdAndNameIgnoreCase(UUID userId, String name);

    boolean existsByUserId(UUID userId);
}
