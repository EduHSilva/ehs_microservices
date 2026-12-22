package com.edu.silva.budgets.controllers;

import com.edu.silva.budgets.domain.dtos.requests.NewClientRequestDTO;
import com.edu.silva.budgets.domain.dtos.requests.UpdateClientRequestDTO;
import com.edu.silva.budgets.domain.dtos.responses.ClientResponseDTO;
import com.edu.silva.budgets.domain.enums.ClientStatus;
import com.edu.silva.budgets.infra.exceptions.CustomExceptions;
import com.edu.silva.budgets.infra.exceptions.GlobalExceptionsHandler;
import com.edu.silva.budgets.services.ClientService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.web.servlet.client.RestTestClient;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ClientControllerTest {

    private RestTestClient client;

    @Mock
    private ClientService service;

    @BeforeEach
    void setUp() {
        client = RestTestClient.bindToController(new ClientController(service))
                .configureServer(builder -> builder.setControllerAdvice(new GlobalExceptionsHandler()))
                .defaultHeader("Content-Type", "application/json")
                .build();
    }

    private ClientResponseDTO clientDto(UUID id, ClientStatus status) {
        ClientResponseDTO dto = new ClientResponseDTO();
        dto.setId(id);
        dto.setName("Cliente");
        dto.setEmail("cliente@example.com");
        dto.setPhone("11999999999");
        dto.setObservations("Observação");
        dto.setStatus(status);
        return dto;
    }

    @Test
    void shouldListClientsWithPaginationLinks() {
        UUID id = UUID.randomUUID();
        Page<ClientResponseDTO> page =
                new PageImpl<>(List.of(clientDto(id, ClientStatus.NEW)), PageRequest.of(0, 10), 1);
        when(service.findAll(0, 10, null, null)).thenReturn(page);

        client.get()
                .uri("/clients")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Find all clients successfully")
                .jsonPath("$.data.total").isEqualTo(1)
                .jsonPath("$.data.items[0].name").isEqualTo("Cliente")
                .jsonPath("$.links.self").isEqualTo("/budgets/clients?page=0&size=10");
    }

    @Test
    void shouldForwardFiltersAndPaginationToService() {
        UUID id = UUID.randomUUID();
        Page<ClientResponseDTO> page =
                new PageImpl<>(List.of(clientDto(id, ClientStatus.WORKING)), PageRequest.of(1, 5), 6);
        when(service.findAll(1, 5, "Cli", "WORKING")).thenReturn(page);

        client.get()
                .uri("/clients?page=1&size=5&name=Cli&status=WORKING")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.data.page").isEqualTo(1)
                .jsonPath("$.links.prev").isEqualTo("/budgets/clients?page=0&size=5");

        verify(service).findAll(1, 5, "Cli", "WORKING");
    }

    @Test
    void shouldCreateClient() {
        UUID id = UUID.randomUUID();
        NewClientRequestDTO request =
                new NewClientRequestDTO("cliente@example.com", "Cliente", "11999999999", "Observação");
        when(service.save(any(NewClientRequestDTO.class))).thenReturn(clientDto(id, ClientStatus.NEW));

        client.post()
                .uri("/clients")
                .body(request)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Client successfully saved")
                .jsonPath("$.data.id").isEqualTo(id.toString())
                .jsonPath("$.links.self").isEqualTo("/budgets/clients/" + id);

        ArgumentCaptor<NewClientRequestDTO> captor = ArgumentCaptor.forClass(NewClientRequestDTO.class);
        verify(service).save(captor.capture());
        assertThat(captor.getValue().email()).isEqualTo("cliente@example.com");
        assertThat(captor.getValue().name()).isEqualTo("Cliente");
    }

    @Test
    void shouldReturnBadRequestWhenCreatingInvalidClient() {
        NewClientRequestDTO request =
                new NewClientRequestDTO("not-an-email", "Cliente", "11999999999", null);

        client.post()
                .uri("/clients")
                .body(request)
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.message").value(String.class, message ->
                        assertThat(message).contains("email"));
    }

    @Test
    void shouldFindClientById() {
        UUID id = UUID.randomUUID();
        when(service.findById(id)).thenReturn(clientDto(id, ClientStatus.NEW));

        client.get()
                .uri("/clients/" + id)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Client successfully retrieved")
                .jsonPath("$.data.id").isEqualTo(id.toString())
                .jsonPath("$.links.self").isEqualTo("/budgets/clients/" + id);

        verify(service).findById(id);
    }

    @Test
    void shouldReturnNotFoundWhenClientDoesNotExist() {
        UUID id = UUID.randomUUID();
        when(service.findById(id))
                .thenThrow(new CustomExceptions.EntityNotFoundException("Client", id));

        client.get()
                .uri("/clients/" + id)
                .exchange()
                .expectStatus().isNotFound()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Client não encontrado: " + id);
    }

    @Test
    void shouldDeleteClient() {
        UUID id = UUID.randomUUID();

        client.delete()
                .uri("/clients/" + id)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Client successfully deleted");

        verify(service).delete(id);
    }

    @Test
    void shouldUpdateClient() {
        UUID id = UUID.randomUUID();
        UpdateClientRequestDTO request = new UpdateClientRequestDTO(
                "Nome atualizado", "cliente@example.com", "11999999999", null, ClientStatus.WORKING);
        when(service.update(id, request)).thenReturn(clientDto(id, ClientStatus.WORKING));

        client.put()
                .uri("/clients/" + id)
                .body(request)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Client successfully updated")
                .jsonPath("$.data.status").isEqualTo("WORKING")
                .jsonPath("$.links.edit").isEqualTo("/budgets/clients/" + id);

        verify(service).update(id, request);
    }
}
