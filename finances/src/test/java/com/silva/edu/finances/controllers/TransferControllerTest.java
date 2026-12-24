package com.silva.edu.finances.controllers;

import com.silva.edu.finances.domain.dtos.request.TransferRequest;
import com.silva.edu.finances.domain.dtos.request.UpdateTransferRequest;
import com.silva.edu.finances.domain.dtos.response.TransferResponse;
import com.silva.edu.finances.infra.exceptions.CustomExceptions;
import com.silva.edu.finances.infra.exceptions.GlobalExceptionsHandler;
import com.silva.edu.finances.services.TransferService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransferControllerTest {

    @Mock
    private TransferService service;

    private RestTestClient client;

    @BeforeEach
    void setUp() {
        client = RestTestClient.bindToController(new TransferController(service))
                .configureServer(builder -> builder.setControllerAdvice(new GlobalExceptionsHandler()))
                .build();
    }

    private TransferResponse response(UUID transferId) {
        return new TransferResponse(transferId, "ACC-1", "ACC-2", BigDecimal.valueOf(100),
                LocalDate.of(2026, 11, 10), "Transferência", "OK", UUID.randomUUID(), UUID.randomUUID());
    }

    @Test
    void createsTransfer() {
        UUID transferId = UUID.randomUUID();
        when(service.create(any(TransferRequest.class))).thenReturn(response(transferId));

        client.post().uri("/transfers")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"fromAccountId":"ACC-1","toAccountId":"ACC-2","value":100.00,"date":"2026-11-10","title":"Transferência"}
                        """)
                .exchange()
                .expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Transfer successfully saved")
                .jsonPath("$.data.transferId").isEqualTo(transferId.toString())
                .jsonPath("$.links.self").isEqualTo("/transfers/" + transferId);

        ArgumentCaptor<TransferRequest> captor = ArgumentCaptor.forClass(TransferRequest.class);
        verify(service).create(captor.capture());
        assertThat(captor.getValue().fromAccountId()).isEqualTo("ACC-1");
        assertThat(captor.getValue().toAccountId()).isEqualTo("ACC-2");
        assertThat(captor.getValue().value()).isEqualByComparingTo(BigDecimal.valueOf(100));
        assertThat(captor.getValue().date()).isEqualTo(LocalDate.of(2026, 11, 10));
    }

    @Test
    void rejectsInvalidTransferPayload() {
        client.post().uri("/transfers")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"fromAccountId":"ACC-1","toAccountId":"ACC-2","value":0,"date":"2026-11-10"}
                        """)
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Invalid request");

        verify(service, never()).create(any());
    }

    @Test
    void findsTransfer() {
        UUID transferId = UUID.randomUUID();
        when(service.find(transferId)).thenReturn(response(transferId));

        client.get().uri("/transfers/{id}", transferId)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Transfer found successfully")
                .jsonPath("$.data.transferId").isEqualTo(transferId.toString())
                .jsonPath("$.links.self").isEqualTo("/transfers/" + transferId);

        verify(service).find(transferId);
    }

    @Test
    void returnsNotFoundWhenTransferDoesNotExist() {
        UUID transferId = UUID.randomUUID();
        when(service.find(transferId))
                .thenThrow(new CustomExceptions.EntityNotFoundException("Transfer", transferId));

        client.get().uri("/transfers/{id}", transferId)
                .exchange()
                .expectStatus().isNotFound()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Transfer não encontrado: " + transferId);
    }

    @Test
    void updatesTransfer() {
        UUID transferId = UUID.randomUUID();
        when(service.update(eq(transferId), any(UpdateTransferRequest.class))).thenReturn(response(transferId));

        client.put().uri("/transfers/{id}", transferId)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"value":150.00,"date":"2026-11-11","title":"Nova"}
                        """)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Transfer successfully updated")
                .jsonPath("$.data.transferId").isEqualTo(transferId.toString());

        ArgumentCaptor<UpdateTransferRequest> captor = ArgumentCaptor.forClass(UpdateTransferRequest.class);
        verify(service).update(eq(transferId), captor.capture());
        assertThat(captor.getValue().value()).isEqualByComparingTo(BigDecimal.valueOf(150));
        assertThat(captor.getValue().title()).isEqualTo("Nova");
    }

    @Test
    void rejectsInvalidTransferUpdate() {
        UUID transferId = UUID.randomUUID();
        client.put().uri("/transfers/{id}", transferId)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"value":10.00}
                        """)
                .exchange()
                .expectStatus().isBadRequest();

        verify(service, never()).update(any(), any());
    }

    @Test
    void deletesTransfer() {
        UUID transferId = UUID.randomUUID();

        client.delete().uri("/transfers/{id}", transferId)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Transfer successfully deleted");

        verify(service).delete(transferId);
    }

    @Test
    void returns402PlanLimitExceededWhenCreatingTransferOnFreePlan() {
        when(service.create(any(TransferRequest.class)))
                .thenThrow(new CustomExceptions.PlanLimitExceededException(
                        "transfers", 0, null, "Transferências disponíveis apenas no plano pago."));

        client.post().uri("/transfers")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"fromAccountId":"ACC-1","toAccountId":"ACC-2","value":100.00,"date":"2026-11-10"}
                        """)
                .exchange()
                .expectStatus().isEqualTo(org.springframework.http.HttpStatus.PAYMENT_REQUIRED)
                .expectBody()
                .jsonPath("$.code").isEqualTo("PLAN_LIMIT_EXCEEDED")
                .jsonPath("$.feature").isEqualTo("transfers")
                .jsonPath("$.limit").isEqualTo(0)
                .jsonPath("$.current").isEmpty()
                .jsonPath("$.message").isEqualTo("Transferências disponíveis apenas no plano pago.");
    }
}
