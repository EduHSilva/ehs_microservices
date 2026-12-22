package com.silva.edu.finances.controllers;

import com.silva.edu.finances.domain.dtos.request.AddRecurrenceRequestDTO;
import com.silva.edu.finances.domain.dtos.request.UpdateRecurrenceRequestDTO;
import com.silva.edu.finances.domain.dtos.response.RecurrenceResponseDTO;
import com.silva.edu.finances.domain.enums.RecurrenceStatus;
import com.silva.edu.finances.domain.enums.RecurrenceType;
import com.silva.edu.finances.infra.exceptions.CustomExceptions;
import com.silva.edu.finances.infra.exceptions.GlobalExceptionsHandler;
import com.silva.edu.finances.services.RecurrenceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RecurrenceControllerTest {

    @Mock
    private RecurrenceService service;

    private RestTestClient client;

    @BeforeEach
    void setUp() {
        client = RestTestClient.bindToController(new RecurrenceController(service))
                .configureServer(builder -> builder.setControllerAdvice(new GlobalExceptionsHandler()))
                .build();
    }

    private RecurrenceResponseDTO dto(UUID id, String title) {
        RecurrenceResponseDTO dto = new RecurrenceResponseDTO();
        dto.setId(id);
        dto.setTitle(title);
        dto.setDay(10);
        dto.setValue(BigDecimal.valueOf(100));
        dto.setType(RecurrenceType.MONTH);
        dto.setStatus(RecurrenceStatus.ACTIVE);
        return dto;
    }

    @Test
    void listsRecurrencesPaged() {
        UUID id = UUID.randomUUID();
        when(service.findAll(0, 10, "ACC-1")).thenReturn(new PageImpl<>(List.of(dto(id, "Aluguel")),
                PageRequest.of(0, 10), 1));

        client.get().uri("/recurrences?accountId=ACC-1")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Find all recurrence successfully")
                .jsonPath("$.data.items[0].title").isEqualTo("Aluguel")
                .jsonPath("$.links.self").isEqualTo("/recurrences?page=0&size=10");
    }

    @Test
    void findsRecurrenceById() {
        UUID id = UUID.randomUUID();
        when(service.findById(id)).thenReturn(dto(id, "Aluguel"));

        client.get().uri("/recurrences/{id}", id)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Recurrence find successfully")
                .jsonPath("$.data.id").isEqualTo(id.toString())
                .jsonPath("$.links.self").isEqualTo("/recurrences/" + id);
    }

    @Test
    void savesRecurrence() {
        UUID id = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        when(service.save(any(AddRecurrenceRequestDTO.class))).thenReturn(dto(id, "Aluguel"));

        client.post().uri("/recurrences")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"day":10,"income":false,"categoryID":"%s","type":"MONTH","value":100.00,"title":"Aluguel","accountId":"ACC-1"}
                        """.formatted(categoryId))
                .exchange()
                .expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Recurrence successfully saved")
                .jsonPath("$.data.id").isEqualTo(id.toString());

        ArgumentCaptor<AddRecurrenceRequestDTO> captor = ArgumentCaptor.forClass(AddRecurrenceRequestDTO.class);
        verify(service).save(captor.capture());
        assertThat(captor.getValue().categoryID()).isEqualTo(categoryId);
        assertThat(captor.getValue().type()).isEqualTo(RecurrenceType.MONTH);
        assertThat(captor.getValue().day()).isEqualTo(10);
    }

    @Test
    void rejectsInvalidRecurrencePayload() {
        client.post().uri("/recurrences")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"day":0,"income":false,"type":"MONTH","value":100.00,"title":"Aluguel"}
                        """)
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Invalid request");

        verify(service, never()).save(any());
    }

    @Test
    void updatesRecurrence() {
        UUID id = UUID.randomUUID();
        when(service.update(eq(id), any(UpdateRecurrenceRequestDTO.class))).thenReturn(dto(id, "Aluguel novo"));

        client.put().uri("/recurrences/{id}", id)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"day":15,"title":"Aluguel novo","value":120.00,"status":"ACTIVE"}
                        """)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Recurrence successfully updated")
                .jsonPath("$.data.title").isEqualTo("Aluguel novo");

        ArgumentCaptor<UpdateRecurrenceRequestDTO> captor = ArgumentCaptor.forClass(UpdateRecurrenceRequestDTO.class);
        verify(service).update(eq(id), captor.capture());
        assertThat(captor.getValue().day()).isEqualTo(15);
        assertThat(captor.getValue().value()).isEqualByComparingTo(BigDecimal.valueOf(120));
    }

    @Test
    void rejectsInvalidRecurrenceUpdate() {
        UUID id = UUID.randomUUID();
        client.put().uri("/recurrences/{id}", id)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"day":30,"title":"","value":120.00}
                        """)
                .exchange()
                .expectStatus().isBadRequest();

        verify(service, never()).update(any(), any());
    }

    @Test
    void deletesRecurrence() {
        UUID id = UUID.randomUUID();

        client.delete().uri("/recurrences/{id}", id)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Recurrence successfully deleted");

        verify(service).delete(id);
    }

    @Test
    void returnsNotFoundForUnknownRecurrence() {
        UUID id = UUID.randomUUID();
        when(service.findById(id)).thenThrow(new CustomExceptions.EntityNotFoundException("Recurrence", id));

        client.get().uri("/recurrences/{id}", id)
                .exchange()
                .expectStatus().isNotFound()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Recurrence não encontrado: " + id);
    }

    @Test
    void confirmsRecurrenceWithoutBody() {
        UUID id = UUID.randomUUID();
        when(service.confirm(eq(id), isNull())).thenReturn(dto(id, "Aluguel"));

        client.post().uri("/recurrences/{id}/confirm", id)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Recurrence confirmed successfully");

        verify(service).confirm(eq(id), isNull());
    }

    @Test
    void confirmsRecurrenceWithValue() {
        UUID id = UUID.randomUUID();
        when(service.confirm(eq(id), eq(new BigDecimal("130.00")))).thenReturn(dto(id, "Aluguel"));

        client.post().uri("/recurrences/{id}/confirm", id)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"value":130.00}
                        """)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Recurrence confirmed successfully");

        verify(service).confirm(eq(id), eq(new BigDecimal("130.00")));
    }
}
