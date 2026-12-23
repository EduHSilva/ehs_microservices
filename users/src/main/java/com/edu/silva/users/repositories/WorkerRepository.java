package com.edu.silva.users.repositories;

import com.edu.silva.users.domain.entities.Worker;
import com.edu.silva.users.domain.enums.WorkerType;
import lombok.NonNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface WorkerRepository extends JpaRepository<@NonNull Worker, @NonNull UUID> {
    Page<@NonNull Worker> findByUserId(UUID userId, Pageable pageable);

    Page<@NonNull Worker> findByUserIdAndNameContainingIgnoreCase(UUID userId, String name, Pageable pageable);

    Page<@NonNull Worker> findByUserIdAndType(UUID userId, WorkerType type, Pageable pageable);

    Page<@NonNull Worker> findByUserIdAndNameContainingIgnoreCaseAndType(
            UUID userId, String name, WorkerType type, Pageable pageable);

    Optional<Worker> findByIdAndUserId(UUID id, UUID userId);

    boolean existsByCpfAndUserId(String cpf, UUID userId);

    boolean existsByCpfAndUserIdAndIdNot(String cpf, UUID userId, UUID id);
}
