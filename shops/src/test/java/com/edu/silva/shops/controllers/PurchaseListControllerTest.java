package com.edu.silva.shops.controllers;

import com.edu.silva.shops.domain.dtos.response.PurchaseListDTO;
import com.edu.silva.shops.domain.enums.FinanceSyncStatus;
import com.edu.silva.shops.infra.exceptions.CustomExceptions;
import com.edu.silva.shops.infra.exceptions.GlobalExceptionsHandler;
import com.edu.silva.shops.services.PurchaseListService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.client.RestTestClient;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PurchaseListControllerTest {

    @Mock
    private PurchaseListService service;

    private RestTestClient client;

    @BeforeEach
    void setUp() {
        PurchaseListController controller = new PurchaseListController(service);
        client = RestTestClient.bindToController(controller)
                .configureServer(builder -> builder.setControllerAdvice(new GlobalExceptionsHandler()))
                .defaultHeader("Content-Type", "application/json")
                .build();
    }

    @Test
    void shouldListPurchaseLists() {
        PurchaseListDTO dto = new PurchaseListDTO(
                UUID.randomUUID(),
                "Compra 05/03/2026",
                LocalDate.of(2026, 3, 5),
                "Mercado",
                null,
                Instant.now(),
                Instant.now(),
                2,
                new BigDecimal("42.50"),
                FinanceSyncStatus.SYNCED,
                UUID.randomUUID(),
                null,
                Instant.now(),
                "PF-1");
        when(service.list()).thenReturn(List.of(dto));

        client.get().uri("/purchase-lists")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Purchase lists successfully retrieved")
                .jsonPath("$.data[0].title").isEqualTo("Compra 05/03/2026")
                .jsonPath("$.data[0].total").isEqualTo(42.5)
                .jsonPath("$.data[0].itemCount").isEqualTo(2)
                .jsonPath("$.data[0].date").isEqualTo("2026-03-05")
                .jsonPath("$.data[0].financeSyncStatus").isEqualTo("SYNCED");
    }

    @Test
    void shouldRejectInvalidUpdateBody() {
        UUID id = UUID.randomUUID();

        client.put().uri("/purchase-lists/{id}", id)
                .body("""
                        {"title":" ","date":null}
                        """)
                .exchange()
                .expectStatus().isBadRequest();

        verify(service, never()).update(any(), any());
    }

    @Test
    void shouldMapNotFound() {
        UUID id = UUID.randomUUID();
        when(service.get(id)).thenThrow(new CustomExceptions.EntityNotFoundException("Lista de compras", id));

        client.get().uri("/purchase-lists/{id}", id)
                .exchange()
                .expectStatus().isNotFound()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Lista de compras não encontrado: " + id);
    }

    @Test
    void shouldRetryFinanceSync() {
        UUID id = UUID.randomUUID();
        PurchaseListDTO dto = new PurchaseListDTO(
                id, "Compra", LocalDate.of(2026, 3, 5), null, null, Instant.now(), Instant.now(),
                1, new BigDecimal("10.00"), FinanceSyncStatus.SYNCED, UUID.randomUUID(), null, Instant.now(), "PF-1");
        when(service.retryFinanceSync(id)).thenReturn(dto);

        client.post().uri("/purchase-lists/{id}/finance-sync/retry", id)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Finance synchronization processed")
                .jsonPath("$.data.financeSyncStatus").isEqualTo("SYNCED");
    }

    @Test
    void shouldReturnConflictOnRetryWithoutSettings() {
        UUID id = UUID.randomUUID();
        when(service.retryFinanceSync(id))
                .thenThrow(new CustomExceptions.ConflictException("Ative a integração com o Finanças nas configurações"));

        client.post().uri("/purchase-lists/{id}/finance-sync/retry", id)
                .exchange()
                .expectStatus().isEqualTo(409)
                .expectBody()
                .jsonPath("$.message").isEqualTo("Ative a integração com o Finanças nas configurações");
    }
}
