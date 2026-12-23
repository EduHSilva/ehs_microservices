package com.edu.silva.users.services;

import com.edu.silva.users.domain.dtos.requests.NewWorkerRequestDTO;
import com.edu.silva.users.domain.dtos.requests.UpdateWorkerRequestDTO;
import com.edu.silva.users.domain.dtos.responses.WorkerResponseDTO;
import lombok.NonNull;
import org.springframework.data.domain.Page;

import java.util.UUID;

public interface WorkerService {
    WorkerResponseDTO save(UUID userId, NewWorkerRequestDTO request);

    void delete(UUID userId, UUID id);

    Page<@NonNull WorkerResponseDTO> findAll(UUID userId, int page, int size, String name, String type);

    WorkerResponseDTO findById(UUID userId, UUID id);

    WorkerResponseDTO update(UUID userId, UUID id, UpdateWorkerRequestDTO request);
}
