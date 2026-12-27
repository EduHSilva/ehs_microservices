package com.edu.silva.users.unit.controllers;

import com.edu.silva.users.controllers.WorkerController;
import com.edu.silva.users.domain.dtos.requests.NewWorkerRequestDTO;
import com.edu.silva.users.domain.dtos.requests.UpdateWorkerRequestDTO;
import com.edu.silva.users.domain.dtos.responses.WorkerResponseDTO;
import com.edu.silva.users.domain.entities.User;
import com.edu.silva.users.domain.enums.UserRole;
import com.edu.silva.users.domain.enums.UserStatus;
import com.edu.silva.users.domain.enums.WorkerType;
import com.edu.silva.users.infra.exceptions.CustomExceptions;
import com.edu.silva.users.infra.exceptions.GlobalExceptionsHandler;
import com.edu.silva.users.services.WorkerService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.client.RestTestClient;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WorkerControllerTest {

    private RestTestClient client;

    @Mock
    private WorkerService service;

    private UUID userId;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        User principal = new User("tester", "test@example.com", "secret", List.of(UserRole.BUDGETS));
        principal.setId(userId);
        principal.setStatus(UserStatus.OK);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));

        client = RestTestClient.bindToController(new WorkerController(service))
                .configureServer(builder -> builder
                        .setControllerAdvice(new GlobalExceptionsHandler())
                        .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver()))
                .defaultHeader("Content-Type", "application/json")
                .build();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private WorkerResponseDTO workerDto(UUID id, WorkerType type) {
        WorkerResponseDTO dto = new WorkerResponseDTO();
        dto.setId(id);
        dto.setName("João");
        dto.setEmail("joao@example.com");
        dto.setPhone("11999999999");
        dto.setCpf("52998224725");
        dto.setType(type);
        return dto;
    }

    @Test
    void shouldListWorkersWithPaginationLinks() {
        UUID id = UUID.randomUUID();
        Page<WorkerResponseDTO> page =
                new PageImpl<>(List.of(workerDto(id, WorkerType.FUNCIONARIO)), PageRequest.of(0, 10), 1);
        when(service.findAll(userId, 0, 10, null, null)).thenReturn(page);

        client.get()
                .uri("/workers")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Profissionais listados com sucesso")
                .jsonPath("$.data.total").isEqualTo(1)
                .jsonPath("$.data.items[0].name").isEqualTo("João")
                .jsonPath("$.data.items[0].cpf").isEqualTo("52998224725")
                .jsonPath("$.data.items[0].type").isEqualTo("FUNCIONARIO")
                .jsonPath("$.data.items[0].status").doesNotExist()
                .jsonPath("$.data.items[0].userId").doesNotExist()
                .jsonPath("$.links.self").isEqualTo("/workers?page=0&size=10");
    }

    @Test
    void shouldForwardFiltersAndPaginationToService() {
        UUID id = UUID.randomUUID();
        Page<WorkerResponseDTO> page =
                new PageImpl<>(List.of(workerDto(id, WorkerType.AJUDANTE)), PageRequest.of(1, 5), 6);
        when(service.findAll(userId, 1, 5, "Jo", "AJUDANTE")).thenReturn(page);

        client.get()
                .uri("/workers?page=1&size=5&name=Jo&type=AJUDANTE")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.data.page").isEqualTo(1)
                .jsonPath("$.links.prev").isEqualTo("/workers?page=0&size=5");

        verify(service).findAll(userId, 1, 5, "Jo", "AJUDANTE");
    }

    @Test
    void shouldReturnBadRequestWhenTypeFilterIsInvalid() {
        when(service.findAll(userId, 0, 10, null, "invalid"))
                .thenThrow(new CustomExceptions.InvalidStatusException("Status inválido para WorkerType: invalid"));

        client.get()
                .uri("/workers?type=invalid")
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Status inválido para WorkerType: invalid");
    }

    @Test
    void shouldCreateWorkerForAuthenticatedUser() {
        UUID id = UUID.randomUUID();
        NewWorkerRequestDTO request = new NewWorkerRequestDTO(
                "João", "joao@example.com", "11999999999", "52998224725", WorkerType.FUNCIONARIO);
        when(service.save(eq(userId), any(NewWorkerRequestDTO.class)))
                .thenReturn(workerDto(id, WorkerType.FUNCIONARIO));

        client.post()
                .uri("/workers")
                .body(request)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Profissional salvo com sucesso")
                .jsonPath("$.data.id").isEqualTo(id.toString())
                .jsonPath("$.links.self").isEqualTo("/workers/" + id);

        ArgumentCaptor<NewWorkerRequestDTO> captor = ArgumentCaptor.forClass(NewWorkerRequestDTO.class);
        verify(service).save(eq(userId), captor.capture());
        assertThat(captor.getValue().name()).isEqualTo("João");
        assertThat(captor.getValue().email()).isEqualTo("joao@example.com");
        assertThat(captor.getValue().cpf()).isEqualTo("52998224725");
        assertThat(captor.getValue().type()).isEqualTo(WorkerType.FUNCIONARIO);
    }

    @Test
    void shouldReturnBadRequestWhenCreatingInvalidWorker() {
        NewWorkerRequestDTO request = new NewWorkerRequestDTO(
                "João", "not-an-email", "11999999999", "52998224725", WorkerType.FUNCIONARIO);

        client.post()
                .uri("/workers")
                .body(request)
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.message").value(String.class, message ->
                        assertThat(message).contains("e-mail"));

        verify(service, never()).save(any(), any());
    }

    @Test
    void shouldReturnBadRequestWhenCreatingWorkerWithoutRequiredFields() {
        NewWorkerRequestDTO request = new NewWorkerRequestDTO(
                "João", "joao@example.com", null, "", null);

        client.post()
                .uri("/workers")
                .body(request)
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.message").value(String.class, message ->
                        assertThat(message).isNotBlank());

        verify(service, never()).save(any(), any());
    }

    @Test
    void shouldReturnConflictWhenCpfAlreadyExists() {
        NewWorkerRequestDTO request = new NewWorkerRequestDTO(
                "João", "joao@example.com", "11999999999", "52998224725", WorkerType.FUNCIONARIO);
        when(service.save(eq(userId), any(NewWorkerRequestDTO.class)))
                .thenThrow(new CustomExceptions.ConflictException("CPF já cadastrado"));

        client.post()
                .uri("/workers")
                .body(request)
                .exchange()
                .expectStatus().isEqualTo(409)
                .expectBody()
                .jsonPath("$.message").isEqualTo("CPF já cadastrado");
    }

    @Test
    void shouldReturnBadRequestWhenCpfIsInvalid() {
        NewWorkerRequestDTO request = new NewWorkerRequestDTO(
                "João", "joao@example.com", "11999999999", "11111111111", WorkerType.FUNCIONARIO);
        when(service.save(eq(userId), any(NewWorkerRequestDTO.class)))
                .thenThrow(new CustomExceptions.BadRequestException("CPF inválido: informe 11 dígitos válidos"));

        client.post()
                .uri("/workers")
                .body(request)
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.message").isEqualTo("CPF inválido: informe 11 dígitos válidos");
    }

    @Test
    void shouldFindWorkerByIdForAuthenticatedUser() {
        UUID id = UUID.randomUUID();
        when(service.findById(userId, id)).thenReturn(workerDto(id, WorkerType.FUNCIONARIO));

        client.get()
                .uri("/workers/" + id)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Profissional encontrado com sucesso")
                .jsonPath("$.data.id").isEqualTo(id.toString())
                .jsonPath("$.data.type").isEqualTo("FUNCIONARIO")
                .jsonPath("$.data.userId").doesNotExist()
                .jsonPath("$.links.self").isEqualTo("/workers/" + id);

        verify(service).findById(userId, id);
    }

    @Test
    void shouldReturnNotFoundWhenWorkerDoesNotExistOrBelongsToAnotherUser() {
        UUID id = UUID.randomUUID();
        when(service.findById(userId, id))
                .thenThrow(new CustomExceptions.EntityNotFoundException("Worker", id));

        client.get()
                .uri("/workers/" + id)
                .exchange()
                .expectStatus().isNotFound()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Profissional não encontrado: " + id);

        verify(service).findById(userId, id);
    }

    @Test
    void shouldDeleteWorker() {
        UUID id = UUID.randomUUID();

        client.delete()
                .uri("/workers/" + id)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Profissional excluído com sucesso");

        verify(service).delete(userId, id);
    }

    @Test
    void shouldUpdateWorker() {
        UUID id = UUID.randomUUID();
        UpdateWorkerRequestDTO request = new UpdateWorkerRequestDTO(
                "João Atualizado", "joao@example.com", "11999999999", "52998224725", WorkerType.TERCEIRO);
        when(service.update(userId, id, request)).thenReturn(workerDto(id, WorkerType.TERCEIRO));

        client.put()
                .uri("/workers/" + id)
                .body(request)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Profissional atualizado com sucesso")
                .jsonPath("$.data.type").isEqualTo("TERCEIRO")
                .jsonPath("$.links.edit").isEqualTo("/workers/" + id);

        verify(service).update(userId, id, request);
    }

    @Test
    void shouldReturnNotFoundWhenUpdatingMissingWorker() {
        UUID id = UUID.randomUUID();
        UpdateWorkerRequestDTO request = new UpdateWorkerRequestDTO(
                "João", "joao@example.com", "11999999999", "52998224725", WorkerType.FUNCIONARIO);
        when(service.update(userId, id, request))
                .thenThrow(new CustomExceptions.EntityNotFoundException("Worker", id));

        client.put()
                .uri("/workers/" + id)
                .body(request)
                .exchange()
                .expectStatus().isNotFound()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Profissional não encontrado: " + id);
    }

    @Test
    void shouldReturnConflictWhenUpdatingToExistingCpf() {
        UUID id = UUID.randomUUID();
        UpdateWorkerRequestDTO request = new UpdateWorkerRequestDTO(
                "João", "joao@example.com", "11999999999", "52998224725", WorkerType.FUNCIONARIO);
        when(service.update(userId, id, request))
                .thenThrow(new CustomExceptions.ConflictException("CPF já cadastrado"));

        client.put()
                .uri("/workers/" + id)
                .body(request)
                .exchange()
                .expectStatus().isEqualTo(409)
                .expectBody()
                .jsonPath("$.message").isEqualTo("CPF já cadastrado");
    }
}
