package com.edu.silva.users.unit.services;

import com.edu.silva.users.domain.dtos.requests.NewWorkerRequestDTO;
import com.edu.silva.users.domain.dtos.requests.UpdateWorkerRequestDTO;
import com.edu.silva.users.domain.dtos.responses.WorkerResponseDTO;
import com.edu.silva.users.domain.entities.Worker;
import com.edu.silva.users.domain.enums.WorkerStatus;
import com.edu.silva.users.domain.enums.WorkerType;
import com.edu.silva.users.infra.exceptions.CustomExceptions;
import com.edu.silva.users.repositories.WorkerRepository;
import com.edu.silva.users.services.impl.WorkerServiceImpl;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WorkerServiceImplTest {

    private static final String VALID_CPF = "52998224725";
    private static final String FORMATTED_CPF = "529.982.247-25";

    @Mock
    private WorkerRepository repository;

    @InjectMocks
    private WorkerServiceImpl service;

    private UUID userId;
    private UUID otherUserId;
    private UUID workerId;
    private Worker worker;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        otherUserId = UUID.randomUUID();
        workerId = UUID.randomUUID();

        worker = new Worker();
        worker.setId(workerId);
        worker.setName("João");
        worker.setEmail("joao@example.com");
        worker.setPhone("11999999999");
        worker.setCpf(VALID_CPF);
        worker.setType(WorkerType.FUNCIONARIO);
        worker.setStatus(WorkerStatus.ACTIVE);
        worker.setUserId(userId);
    }

    private Page<Worker> pageOf(Worker... workers) {
        return new PageImpl<>(List.of(workers), PageRequest.of(0, 10), workers.length);
    }

    @Test
    void shouldDeclareSoftDeleteRestrictionsOnEntity() throws Exception {
        SQLDelete delete = Worker.class.getAnnotation(SQLDelete.class);
        assertThat(delete).isNotNull();
        assertThat(delete.sql()).isEqualTo("UPDATE workers SET status = 'DELETED' WHERE id=?");

        SQLRestriction restriction = Worker.class.getAnnotation(SQLRestriction.class);
        assertThat(restriction).isNotNull();
        assertThat(restriction.value()).isEqualTo("status <> 'DELETED'");
    }

    @Test
    void shouldSaveWorkerNormalizingCpfWithActiveStatusAndOwner() {
        NewWorkerRequestDTO request = new NewWorkerRequestDTO(
                "João", "joao@example.com", "11999999999", FORMATTED_CPF, WorkerType.FUNCIONARIO);
        when(repository.existsByCpfAndUserId(VALID_CPF, userId)).thenReturn(false);

        WorkerResponseDTO result = service.save(userId, request);

        ArgumentCaptor<Worker> captor = ArgumentCaptor.forClass(Worker.class);
        verify(repository).save(captor.capture());
        Worker saved = captor.getValue();
        assertThat(saved.getName()).isEqualTo("João");
        assertThat(saved.getEmail()).isEqualTo("joao@example.com");
        assertThat(saved.getPhone()).isEqualTo("11999999999");
        assertThat(saved.getCpf()).isEqualTo(VALID_CPF);
        assertThat(saved.getType()).isEqualTo(WorkerType.FUNCIONARIO);
        assertThat(saved.getStatus()).isEqualTo(WorkerStatus.ACTIVE);
        assertThat(saved.getUserId()).isEqualTo(userId);

        assertThat(result.getName()).isEqualTo("João");
        assertThat(result.getEmail()).isEqualTo("joao@example.com");
        assertThat(result.getPhone()).isEqualTo("11999999999");
        assertThat(result.getCpf()).isEqualTo(VALID_CPF);
        assertThat(result.getType()).isEqualTo(WorkerType.FUNCIONARIO);
    }

    @Test
    void shouldRejectInvalidCpfOnSave() {
        NewWorkerRequestDTO request = new NewWorkerRequestDTO(
                "João", "joao@example.com", "11999999999", "111.111.111-11", WorkerType.FUNCIONARIO);

        assertThatThrownBy(() -> service.save(userId, request))
                .isInstanceOf(CustomExceptions.BadRequestException.class)
                .hasMessage("CPF inválido: informe 11 dígitos válidos");

        verifyNoInteractions(repository);
    }

    @Test
    void shouldRejectDuplicateCpfForSameUserOnSave() {
        NewWorkerRequestDTO request = new NewWorkerRequestDTO(
                "João", "joao@example.com", "11999999999", VALID_CPF, WorkerType.FUNCIONARIO);
        when(repository.existsByCpfAndUserId(VALID_CPF, userId)).thenReturn(true);

        assertThatThrownBy(() -> service.save(userId, request))
                .isInstanceOf(CustomExceptions.ConflictException.class)
                .hasMessage("CPF já cadastrado");

        verify(repository, never()).save(any(Worker.class));
    }

    @Test
    void shouldAllowSameCpfForAnotherUser() {
        NewWorkerRequestDTO request = new NewWorkerRequestDTO(
                "João", "joao@example.com", "11999999999", VALID_CPF, WorkerType.FUNCIONARIO);
        when(repository.existsByCpfAndUserId(VALID_CPF, otherUserId)).thenReturn(false);

        service.save(otherUserId, request);

        ArgumentCaptor<Worker> captor = ArgumentCaptor.forClass(Worker.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().getUserId()).isEqualTo(otherUserId);
    }

    @Test
    void shouldDeleteWorkerOwnedByUser() {
        when(repository.findByIdAndUserId(workerId, userId)).thenReturn(Optional.of(worker));

        service.delete(userId, workerId);

        verify(repository).findByIdAndUserId(workerId, userId);
        verify(repository).deleteById(workerId);
    }

    @Test
    void shouldNotDeleteWorkerFromAnotherUser() {
        when(repository.findByIdAndUserId(workerId, userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.delete(userId, workerId))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class);

        verify(repository).findByIdAndUserId(workerId, userId);
        verify(repository, never()).deleteById(any(UUID.class));
    }

    @Test
    void shouldFindAllWithoutFiltersForCurrentUser() {
        when(repository.findByUserId(eq(userId), any(Pageable.class))).thenReturn(pageOf(worker));

        Page<WorkerResponseDTO> result = service.findAll(userId, 0, 10, null, null);

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findByUserId(eq(userId), captor.capture());
        assertThat(captor.getValue().getPageNumber()).isZero();
        assertThat(captor.getValue().getPageSize()).isEqualTo(10);
        assertThat(result.getTotalElements()).isEqualTo(1);
        assertThat(result.getContent()).extracting(WorkerResponseDTO::getName).containsExactly("João");
    }

    @Test
    void shouldFindAllByNameOnlyForCurrentUser() {
        when(repository.findByUserIdAndNameContainingIgnoreCase(eq(userId), eq("Joã"), any(Pageable.class)))
                .thenReturn(pageOf(worker));

        Page<WorkerResponseDTO> result = service.findAll(userId, 0, 10, "Joã", null);

        verify(repository).findByUserIdAndNameContainingIgnoreCase(eq(userId), eq("Joã"), any(Pageable.class));
        verify(repository, never()).findByUserId(any(), any(Pageable.class));
        assertThat(result.getContent()).hasSize(1);
    }

    @Test
    void shouldFindAllByTypeOnlyIgnoringCaseForCurrentUser() {
        when(repository.findByUserIdAndType(eq(userId), eq(WorkerType.AJUDANTE), any(Pageable.class)))
                .thenReturn(pageOf(worker));

        Page<WorkerResponseDTO> result = service.findAll(userId, 0, 10, null, "  ajudante ");

        verify(repository).findByUserIdAndType(eq(userId), eq(WorkerType.AJUDANTE), any(Pageable.class));
        assertThat(result.getContent()).hasSize(1);
    }

    @Test
    void shouldFindAllByNameAndTypeForCurrentUser() {
        when(repository.findByUserIdAndNameContainingIgnoreCaseAndType(
                eq(userId), eq("Joã"), eq(WorkerType.TERCEIRO), any(Pageable.class))).thenReturn(pageOf(worker));

        Page<WorkerResponseDTO> result = service.findAll(userId, 0, 10, "Joã", "terceiro");

        verify(repository).findByUserIdAndNameContainingIgnoreCaseAndType(
                eq(userId), eq("Joã"), eq(WorkerType.TERCEIRO), any(Pageable.class));
        assertThat(result.getContent()).hasSize(1);
    }

    @Test
    void shouldTreatBlankFiltersAsAbsent() {
        when(repository.findByUserId(eq(userId), any(Pageable.class))).thenReturn(pageOf(worker));

        Page<WorkerResponseDTO> result = service.findAll(userId, 0, 10, "  ", " ");

        verify(repository).findByUserId(eq(userId), any(Pageable.class));
        assertThat(result.getContent()).hasSize(1);
    }

    @Test
    void shouldRejectInvalidTypeOnFindAll() {
        assertThatThrownBy(() -> service.findAll(userId, 0, 10, null, "invalid"))
                .isInstanceOf(CustomExceptions.InvalidStatusException.class)
                .hasMessage("Status inválido para WorkerType: invalid");

        verifyNoInteractions(repository);
    }

    @Test
    void shouldFindWorkerByIdForCurrentUser() {
        when(repository.findByIdAndUserId(workerId, userId)).thenReturn(Optional.of(worker));

        WorkerResponseDTO result = service.findById(userId, workerId);

        verify(repository).findByIdAndUserId(workerId, userId);
        assertThat(result.getId()).isEqualTo(workerId);
        assertThat(result.getName()).isEqualTo("João");
        assertThat(result.getCpf()).isEqualTo(VALID_CPF);
        assertThat(result.getType()).isEqualTo(WorkerType.FUNCIONARIO);
    }

    @Test
    void shouldThrowWhenWorkerNotFoundById() {
        when(repository.findByIdAndUserId(workerId, userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findById(userId, workerId))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("Profissional não encontrado: " + workerId);
    }

    @Test
    void shouldNotReturnWorkerFromAnotherUser() {
        when(repository.findByIdAndUserId(workerId, otherUserId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findById(otherUserId, workerId))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("Profissional não encontrado: " + workerId);
    }

    @Test
    void shouldUpdateWorkerFieldsAndExcludeSelfFromCpfCheck() {
        when(repository.findByIdAndUserId(workerId, userId)).thenReturn(Optional.of(worker));
        when(repository.existsByCpfAndUserIdAndIdNot(VALID_CPF, userId, workerId)).thenReturn(false);
        when(repository.save(any(Worker.class))).thenAnswer(invocation -> invocation.getArgument(0));
        UpdateWorkerRequestDTO request = new UpdateWorkerRequestDTO(
                "João Atualizado", "joao.novo@example.com", "11888888888", FORMATTED_CPF, WorkerType.TERCEIRO);

        WorkerResponseDTO result = service.update(userId, workerId, request);

        verify(repository).existsByCpfAndUserIdAndIdNot(VALID_CPF, userId, workerId);
        verify(repository).save(worker);
        assertThat(worker.getName()).isEqualTo("João Atualizado");
        assertThat(worker.getEmail()).isEqualTo("joao.novo@example.com");
        assertThat(worker.getPhone()).isEqualTo("11888888888");
        assertThat(worker.getCpf()).isEqualTo(VALID_CPF);
        assertThat(worker.getType()).isEqualTo(WorkerType.TERCEIRO);
        assertThat(result.getName()).isEqualTo("João Atualizado");
        assertThat(result.getType()).isEqualTo(WorkerType.TERCEIRO);
    }

    @Test
    void shouldRejectUpdateToAnotherWorkersCpf() {
        when(repository.findByIdAndUserId(workerId, userId)).thenReturn(Optional.of(worker));
        when(repository.existsByCpfAndUserIdAndIdNot("12345678909", userId, workerId)).thenReturn(true);
        UpdateWorkerRequestDTO request = new UpdateWorkerRequestDTO(
                "João", "joao@example.com", "11999999999", "12345678909", WorkerType.FUNCIONARIO);

        assertThatThrownBy(() -> service.update(userId, workerId, request))
                .isInstanceOf(CustomExceptions.ConflictException.class)
                .hasMessage("CPF já cadastrado");

        verify(repository, never()).save(any(Worker.class));
    }

    @Test
    void shouldRejectInvalidCpfOnUpdate() {
        when(repository.findByIdAndUserId(workerId, userId)).thenReturn(Optional.of(worker));
        UpdateWorkerRequestDTO request = new UpdateWorkerRequestDTO(
                "João", "joao@example.com", "11999999999", "123", WorkerType.FUNCIONARIO);

        assertThatThrownBy(() -> service.update(userId, workerId, request))
                .isInstanceOf(CustomExceptions.BadRequestException.class)
                .hasMessage("CPF inválido: informe 11 dígitos válidos");

        verify(repository, never()).existsByCpfAndUserIdAndIdNot(any(), any(), any());
        verify(repository, never()).save(any(Worker.class));
    }

    @Test
    void shouldThrowWhenUpdatingMissingWorker() {
        when(repository.findByIdAndUserId(workerId, userId)).thenReturn(Optional.empty());
        UpdateWorkerRequestDTO request = new UpdateWorkerRequestDTO(
                "João", "joao@example.com", "11999999999", VALID_CPF, WorkerType.FUNCIONARIO);

        assertThatThrownBy(() -> service.update(userId, workerId, request))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("Profissional não encontrado: " + workerId);

        verify(repository, never()).existsByCpfAndUserIdAndIdNot(any(), any(), any());
        verify(repository, never()).save(any(Worker.class));
    }

    @Test
    void shouldThrowWhenUpdatingWorkerFromAnotherUser() {
        when(repository.findByIdAndUserId(workerId, otherUserId)).thenReturn(Optional.empty());
        UpdateWorkerRequestDTO request = new UpdateWorkerRequestDTO(
                "João", "joao@example.com", "11999999999", VALID_CPF, WorkerType.FUNCIONARIO);

        assertThatThrownBy(() -> service.update(otherUserId, workerId, request))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("Profissional não encontrado: " + workerId);

        verify(repository, never()).save(any(Worker.class));
    }
}
