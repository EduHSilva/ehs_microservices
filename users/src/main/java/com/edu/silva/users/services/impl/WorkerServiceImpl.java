package com.edu.silva.users.services.impl;

import com.edu.silva.users.domain.dtos.requests.NewWorkerRequestDTO;
import com.edu.silva.users.domain.dtos.requests.UpdateWorkerRequestDTO;
import com.edu.silva.users.domain.dtos.responses.WorkerResponseDTO;
import com.edu.silva.users.domain.entities.Worker;
import com.edu.silva.users.domain.enums.WorkerStatus;
import com.edu.silva.users.domain.enums.WorkerType;
import com.edu.silva.users.infra.exceptions.CustomExceptions;
import com.edu.silva.users.infra.validation.CpfValidator;
import com.edu.silva.users.repositories.WorkerRepository;
import com.edu.silva.users.services.WorkerService;
import lombok.NonNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class WorkerServiceImpl implements WorkerService {

    private final WorkerRepository repository;

    public WorkerServiceImpl(WorkerRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional
    public WorkerResponseDTO save(UUID userId, NewWorkerRequestDTO dto) {
        String cpf = CpfValidator.normalizeAndValidate(dto.cpf());
        if (repository.existsByCpfAndUserId(cpf, userId)) {
            throw new CustomExceptions.ConflictException("CPF já cadastrado");
        }

        Worker worker = new Worker();
        worker.setName(dto.name());
        worker.setEmail(dto.email());
        worker.setPhone(dto.phone());
        worker.setCpf(cpf);
        worker.setType(dto.type());
        worker.setStatus(WorkerStatus.ACTIVE);
        worker.setUserId(userId);
        repository.save(worker);
        return new WorkerResponseDTO(worker);
    }

    @Override
    @Transactional
    public void delete(UUID userId, UUID id) {
        repository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new CustomExceptions.EntityNotFoundException(Worker.class.getSimpleName(), id));
        repository.deleteById(id);
    }

    @Override
    public Page<@NonNull WorkerResponseDTO> findAll(UUID userId, int page, int size, String name, String type) {
        Pageable pageable = PageRequest.of(page, size);

        String nameFilter = (name == null || name.isBlank()) ? null : name;
        WorkerType typeFilter = (type == null || type.isBlank()) ? null : parseType(type);

        if (nameFilter != null && typeFilter != null) {
            return repository
                    .findByUserIdAndNameContainingIgnoreCaseAndType(userId, nameFilter, typeFilter, pageable)
                    .map(WorkerResponseDTO::new);
        }

        if (nameFilter != null) {
            return repository
                    .findByUserIdAndNameContainingIgnoreCase(userId, nameFilter, pageable)
                    .map(WorkerResponseDTO::new);
        }

        if (typeFilter != null) {
            return repository
                    .findByUserIdAndType(userId, typeFilter, pageable)
                    .map(WorkerResponseDTO::new);
        }

        return repository.findByUserId(userId, pageable).map(WorkerResponseDTO::new);
    }

    @Override
    public WorkerResponseDTO findById(UUID userId, UUID id) {
        return new WorkerResponseDTO(repository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new CustomExceptions.EntityNotFoundException(Worker.class.getSimpleName(), id)));
    }

    @Override
    @Transactional
    public WorkerResponseDTO update(UUID userId, UUID id, UpdateWorkerRequestDTO dto) {
        Worker worker = repository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new CustomExceptions.EntityNotFoundException(Worker.class.getSimpleName(), id));

        String cpf = CpfValidator.normalizeAndValidate(dto.cpf());
        if (repository.existsByCpfAndUserIdAndIdNot(cpf, userId, id)) {
            throw new CustomExceptions.ConflictException("CPF já cadastrado");
        }

        worker.setName(dto.name());
        worker.setEmail(dto.email());
        worker.setPhone(dto.phone());
        worker.setCpf(cpf);
        worker.setType(dto.type());

        return new WorkerResponseDTO(repository.save(worker));
    }

    private WorkerType parseType(String type) {
        try {
            return WorkerType.valueOf(type.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new CustomExceptions.InvalidStatusException(
                    String.format("Status inválido para %s: %s", WorkerType.class.getSimpleName(), type));
        }
    }
}
