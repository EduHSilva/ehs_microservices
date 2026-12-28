package com.edu.silva.budgets.services;

import com.edu.silva.budgets.domain.dtos.requests.NewClientRequestDTO;
import com.edu.silva.budgets.domain.dtos.requests.UpdateClientRequestDTO;
import com.edu.silva.budgets.domain.dtos.responses.ClientResponseDTO;
import com.edu.silva.budgets.domain.entities.Client;
import com.edu.silva.budgets.domain.enums.ClientStatus;
import com.edu.silva.budgets.infra.config.TenantFilter;
import com.edu.silva.budgets.infra.config.UserContext;
import com.edu.silva.budgets.infra.exceptions.CustomExceptions;
import com.edu.silva.budgets.repositories.ClientRepository;
import com.edu.silva.budgets.services.impl.ClientServiceImpl;
import org.junit.jupiter.api.AfterEach;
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
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ClientServiceImplTest {

    @Mock
    private ClientRepository repository;
    @Mock
    private TenantFilter tenantFilter;

    @InjectMocks
    private ClientServiceImpl service;

    private UUID userId;
    private UUID clientId;
    private Client client;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        clientId = UUID.randomUUID();
        UserContext.setUser(userId);
        lenient().when(tenantFilter.currentUserId()).thenReturn(userId);

        client = new Client();
        client.setId(clientId);
        client.setName("Cliente");
        client.setEmail("cliente@example.com");
        client.setPhone("11999999999");
        client.setObservations("Observação");
        client.setStatus(ClientStatus.NEW);
        client.setUserId(userId);
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    private Page<Client> pageOf(Client... clients) {
        return new PageImpl<>(List.of(clients), PageRequest.of(0, 10), clients.length);
    }

    @Test
    void shouldSaveClientWithNewStatusAndCurrentUser() {
        NewClientRequestDTO request = new NewClientRequestDTO(
                "cliente@example.com", "Cliente", "11999999999", "Observação");

        ClientResponseDTO result = service.save(request);

        verify(tenantFilter).apply();
        ArgumentCaptor<Client> captor = ArgumentCaptor.forClass(Client.class);
        verify(repository).save(captor.capture());
        Client saved = captor.getValue();
        assertThat(saved.getName()).isEqualTo("Cliente");
        assertThat(saved.getEmail()).isEqualTo("cliente@example.com");
        assertThat(saved.getPhone()).isEqualTo("11999999999");
        assertThat(saved.getObservations()).isEqualTo("Observação");
        assertThat(saved.getStatus()).isEqualTo(ClientStatus.NEW);
        assertThat(saved.getUserId()).isEqualTo(userId);

        assertThat(result.getName()).isEqualTo("Cliente");
        assertThat(result.getEmail()).isEqualTo("cliente@example.com");
        assertThat(result.getPhone()).isEqualTo("11999999999");
        assertThat(result.getObservations()).isEqualTo("Observação");
        assertThat(result.getStatus()).isEqualTo(ClientStatus.NEW);
    }

    @Test
    void shouldDeleteClientOwnedByCurrentTenant() {
        when(repository.findByIdAndUserId(clientId, userId)).thenReturn(Optional.of(client));

        service.delete(clientId);

        verify(tenantFilter).apply();
        verify(repository).findByIdAndUserId(clientId, userId);
        verify(repository).deleteById(clientId);
    }

    @Test
    void shouldNotDeleteClientFromAnotherTenant() {
        when(repository.findByIdAndUserId(clientId, userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.delete(clientId))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class);

        verify(repository).findByIdAndUserId(clientId, userId);
        verify(repository, never()).deleteById(any(UUID.class));
    }

    @Test
    void shouldFindAllWithoutFilters() {
        Page<Client> page = pageOf(client);
        when(repository.findAll(any(Pageable.class))).thenReturn(page);

        Page<ClientResponseDTO> result = service.findAll(0, 10, null, null);

        verify(tenantFilter).apply();
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findAll(captor.capture());
        assertThat(captor.getValue().getPageNumber()).isZero();
        assertThat(captor.getValue().getPageSize()).isEqualTo(10);
        assertThat(result.getTotalElements()).isEqualTo(1);
        assertThat(result.getContent()).extracting(ClientResponseDTO::getName).containsExactly("Cliente");
    }

    @Test
    void shouldFindAllByNameOnly() {
        when(repository.findByNameContainingIgnoreCase(eq("Cli"), any(Pageable.class))).thenReturn(pageOf(client));

        Page<ClientResponseDTO> result = service.findAll(0, 10, "Cli", null);

        verify(repository).findByNameContainingIgnoreCase(eq("Cli"), any(Pageable.class));
        verify(repository, never()).findAll(any(Pageable.class));
        assertThat(result.getContent()).hasSize(1);
    }

    @Test
    void shouldFindAllByStatusOnlyIgnoringCase() {
        when(repository.findByStatus(eq(ClientStatus.WORKING), any(Pageable.class))).thenReturn(pageOf(client));

        Page<ClientResponseDTO> result = service.findAll(0, 10, null, "working");

        verify(repository).findByStatus(eq(ClientStatus.WORKING), any(Pageable.class));
        assertThat(result.getContent()).hasSize(1);
    }

    @Test
    void shouldFindAllByNameAndStatus() {
        when(repository.findByNameContainingIgnoreCaseAndStatus(
                eq("Cli"), eq(ClientStatus.DONE), any(Pageable.class))).thenReturn(pageOf(client));

        Page<ClientResponseDTO> result = service.findAll(0, 10, "Cli", "done");

        verify(repository).findByNameContainingIgnoreCaseAndStatus(
                eq("Cli"), eq(ClientStatus.DONE), any(Pageable.class));
        assertThat(result.getContent()).hasSize(1);
    }

    @Test
    void shouldRejectInvalidStatusOnFindAll() {
        assertThatThrownBy(() -> service.findAll(0, 10, null, "invalid"))
                .isInstanceOf(CustomExceptions.InvalidStatusException.class)
                .hasMessage("Status inválido para ClientStatus: invalid");

        verifyNoInteractions(repository);
    }

    @Test
    void shouldFindClientByIdForCurrentTenant() {
        when(repository.findByIdAndUserId(clientId, userId)).thenReturn(Optional.of(client));

        ClientResponseDTO result = service.findById(clientId);

        verify(tenantFilter).apply();
        verify(repository).findByIdAndUserId(clientId, userId);
        assertThat(result.getId()).isEqualTo(clientId);
        assertThat(result.getName()).isEqualTo("Cliente");
    }

    @Test
    void shouldThrowWhenClientNotFoundById() {
        when(repository.findByIdAndUserId(clientId, userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findById(clientId))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("Client não encontrado: " + clientId);
    }

    @Test
    void shouldUseTenantUserForIsolation() {
        UUID otherUser = UUID.randomUUID();
        when(tenantFilter.currentUserId()).thenReturn(otherUser);
        when(repository.findByIdAndUserId(clientId, otherUser)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findById(clientId))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class);

        verify(repository).findByIdAndUserId(clientId, otherUser);
        verify(repository, never()).findByIdAndUserId(eq(clientId), eq(userId));
    }

    @Test
    void shouldUpdateClientFieldsAndStatus() {
        when(repository.findByIdAndUserId(clientId, userId)).thenReturn(Optional.of(client));
        when(repository.save(any(Client.class))).thenAnswer(invocation -> invocation.getArgument(0));
        UpdateClientRequestDTO request = new UpdateClientRequestDTO(
                "Novo Nome", "novo@example.com", "11888888888", "Nova observação", ClientStatus.WORKING);

        ClientResponseDTO result = service.update(clientId, request);

        verify(tenantFilter).apply();
        verify(repository).save(client);
        assertThat(client.getName()).isEqualTo("Novo Nome");
        assertThat(client.getEmail()).isEqualTo("novo@example.com");
        assertThat(client.getPhone()).isEqualTo("11888888888");
        assertThat(client.getObservations()).isEqualTo("Nova observação");
        assertThat(client.getStatus()).isEqualTo(ClientStatus.WORKING);
        assertThat(result.getName()).isEqualTo("Novo Nome");
        assertThat(result.getStatus()).isEqualTo(ClientStatus.WORKING);
    }

    @Test
    void shouldKeepStatusWhenUpdateDoesNotProvideOne() {
        when(repository.findByIdAndUserId(clientId, userId)).thenReturn(Optional.of(client));
        when(repository.save(any(Client.class))).thenAnswer(invocation -> invocation.getArgument(0));
        UpdateClientRequestDTO request = new UpdateClientRequestDTO(
                "Novo Nome", "novo@example.com", "11888888888", null, null);

        ClientResponseDTO result = service.update(clientId, request);

        assertThat(result.getStatus()).isEqualTo(ClientStatus.NEW);
        assertThat(client.getStatus()).isEqualTo(ClientStatus.NEW);
    }

    @Test
    void shouldRejectDeletedStatusOnUpdate() {
        when(repository.findByIdAndUserId(clientId, userId)).thenReturn(Optional.of(client));
        UpdateClientRequestDTO request = new UpdateClientRequestDTO(
                "Novo Nome", "novo@example.com", "11888888888", null, ClientStatus.DELETED);

        assertThatThrownBy(() -> service.update(clientId, request))
                .isInstanceOf(CustomExceptions.InvalidStatusException.class)
                .hasMessage("Status inválido para ClientStatus: DELETED");

        verify(repository, never()).save(any(Client.class));
    }

    @Test
    void shouldThrowWhenUpdatingMissingClient() {
        when(repository.findByIdAndUserId(clientId, userId)).thenReturn(Optional.empty());
        UpdateClientRequestDTO request = new UpdateClientRequestDTO(
                "Novo Nome", "novo@example.com", null, null, null);

        assertThatThrownBy(() -> service.update(clientId, request))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("Client não encontrado: " + clientId);

        verify(repository, never()).save(any(Client.class));
    }
}
