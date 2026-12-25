package com.silva.edu.finances.controllers;

import com.silva.edu.finances.domain.dtos.request.AddCreditCardRequest;
import com.silva.edu.finances.domain.dtos.request.InvoicePaymentRequest;
import com.silva.edu.finances.domain.dtos.request.UpdateCreditCardRequest;
import com.silva.edu.finances.domain.dtos.response.CreditCardInvoicePaymentResponse;
import com.silva.edu.finances.domain.dtos.response.CreditCardInvoiceResponse;
import com.silva.edu.finances.domain.dtos.response.CreditCardResponse;
import com.silva.edu.finances.infra.exceptions.CustomExceptions;
import com.silva.edu.finances.infra.exceptions.GlobalExceptionsHandler;
import com.silva.edu.finances.services.CreditCardService;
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
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreditCardControllerTest {

    @Mock
    private CreditCardService service;

    private RestTestClient client;

    @BeforeEach
    void setUp() {
        client = RestTestClient.bindToController(new CreditCardController(service))
                .configureServer(builder -> builder.setControllerAdvice(new GlobalExceptionsHandler()))
                .build();
    }

    private CreditCardResponse card(UUID id) {
        return new CreditCardResponse(id, "ACC-1", "Cartão", BigDecimal.valueOf(1000), 10, 20,
                "ACTIVE", BigDecimal.valueOf(100));
    }

    private CreditCardInvoiceResponse invoice(UUID cardId, String month) {
        UUID paymentId = UUID.randomUUID();
        return new CreditCardInvoiceResponse(cardId, month, LocalDate.of(2026, 11, 10),
                LocalDate.of(2026, 11, 20), BigDecimal.valueOf(100), BigDecimal.valueOf(40),
                BigDecimal.valueOf(60), "PARTIAL",
                List.of(new CreditCardInvoicePaymentResponse(paymentId, month, BigDecimal.valueOf(40),
                        LocalDate.of(2026, 11, 5), paymentId)));
    }

    @Test
    void listsCards() {
        UUID id = UUID.randomUUID();
        when(service.list("ACC-1")).thenReturn(List.of(card(id)));

        client.get().uri("/cards?accountId=ACC-1")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Credit cards found successfully")
                .jsonPath("$.data[0].id").isEqualTo(id.toString())
                .jsonPath("$.data[0].name").isEqualTo("Cartão");
    }

    @Test
    void findsCardById() {
        UUID id = UUID.randomUUID();
        when(service.get(id)).thenReturn(card(id));

        client.get().uri("/cards/{id}", id)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Credit card found successfully")
                .jsonPath("$.data.id").isEqualTo(id.toString());
    }

    @Test
    void createsCard() {
        UUID id = UUID.randomUUID();
        when(service.create(any(AddCreditCardRequest.class))).thenReturn(card(id));

        client.post().uri("/cards")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"accountId":"ACC-1","name":"Cartão","cardLimit":1000.00,"closingDay":10,"dueDay":20,"initialBalance":50.00}
                        """)
                .exchange()
                .expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Credit card successfully saved")
                .jsonPath("$.data.id").isEqualTo(id.toString());

        ArgumentCaptor<AddCreditCardRequest> captor = ArgumentCaptor.forClass(AddCreditCardRequest.class);
        verify(service).create(captor.capture());
        assertThat(captor.getValue().accountId()).isEqualTo("ACC-1");
        assertThat(captor.getValue().closingDay()).isEqualTo(10);
        assertThat(captor.getValue().initialBalance()).isEqualByComparingTo(BigDecimal.valueOf(50));
    }

    @Test
    void rejectsInvalidCardPayload() {
        client.post().uri("/cards")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"accountId":"ACC-1","name":"Cartão","cardLimit":1000.00,"closingDay":32,"dueDay":20}
                        """)
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Invalid request");

        verify(service, never()).create(any());
    }

    @Test
    void updatesCard() {
        UUID id = UUID.randomUUID();
        when(service.update(eq(id), any(UpdateCreditCardRequest.class))).thenReturn(card(id));

        client.put().uri("/cards/{id}", id)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"name":"Novo nome","cardLimit":2000.00,"closingDay":5,"dueDay":15}
                        """)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Credit card successfully updated");

        ArgumentCaptor<UpdateCreditCardRequest> captor = ArgumentCaptor.forClass(UpdateCreditCardRequest.class);
        verify(service).update(eq(id), captor.capture());
        assertThat(captor.getValue().name()).isEqualTo("Novo nome");
        assertThat(captor.getValue().dueDay()).isEqualTo(15);
    }

    @Test
    void deletesCard() {
        UUID id = UUID.randomUUID();

        client.delete().uri("/cards/{id}", id)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Credit card successfully deleted");

        verify(service).delete(id);
    }

    @Test
    void mapsConflictWhenDeletingCardWithOpenInvoice() {
        UUID id = UUID.randomUUID();
        org.mockito.Mockito.doThrow(new CustomExceptions.ConflictException("Cannot delete a card with open invoices (2026-11)"))
                .when(service).delete(id);

        client.delete().uri("/cards/{id}", id)
                .exchange()
                .expectStatus().isEqualTo(409)
                .expectBody()
                .jsonPath("$.message").isEqualTo("Cannot delete a card with open invoices (2026-11)");
    }

    @Test
    void listsInvoices() {
        UUID id = UUID.randomUUID();
        when(service.invoices(id)).thenReturn(List.of(invoice(id, "2026-11")));

        client.get().uri("/cards/{id}/invoices", id)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Credit card invoices found successfully")
                .jsonPath("$.data[0].invoiceMonth").isEqualTo("2026-11")
                .jsonPath("$.data[0].status").isEqualTo("PARTIAL");
    }

    @Test
    void paysInvoice() {
        UUID id = UUID.randomUUID();
        when(service.payInvoice(eq(id), eq("2026-11"), any(InvoicePaymentRequest.class)))
                .thenReturn(invoice(id, "2026-11"));

        client.post().uri("/cards/{id}/invoices/{month}/payments", id, "2026-11")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"value":50.00,"date":"2026-11-10"}
                        """)
                .exchange()
                .expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Invoice payment successfully saved")
                .jsonPath("$.data.invoiceMonth").isEqualTo("2026-11");

        ArgumentCaptor<InvoicePaymentRequest> captor = ArgumentCaptor.forClass(InvoicePaymentRequest.class);
        verify(service).payInvoice(eq(id), eq("2026-11"), captor.capture());
        assertThat(captor.getValue().value()).isEqualByComparingTo(BigDecimal.valueOf(50));
        assertThat(captor.getValue().date()).isEqualTo(LocalDate.of(2026, 11, 10));
    }

    @Test
    void rejectsInvalidInvoicePaymentPayload() {
        UUID id = UUID.randomUUID();
        client.post().uri("/cards/{id}/invoices/{month}/payments", id, "2026-11")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"value":0,"date":"2026-11-10"}
                        """)
                .exchange()
                .expectStatus().isBadRequest();
        verify(service, never()).payInvoice(any(), any(), any());
    }

    @Test
    void deletesInvoicePayment() {
        UUID cardId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        when(service.deletePayment(cardId, "2026-11", paymentId)).thenReturn(invoice(cardId, "2026-11"));

        client.delete().uri("/cards/{cardId}/invoices/{month}/payments/{paymentId}", cardId, "2026-11", paymentId)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Invoice payment successfully deleted");

        verify(service).deletePayment(cardId, "2026-11", paymentId);
    }

    @Test
    void returns402PlanLimitExceededWhenCreatingCardAbovePlanLimit() {
        when(service.create(any(AddCreditCardRequest.class)))
                .thenThrow(new CustomExceptions.PlanLimitExceededException(
                        "cardsPerAccount", 1, 1L, "Seu plano atual permite no máximo 1 cartão ativo por conta."));

        client.post().uri("/cards")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"accountId":"ACC-1","name":"Cartão","cardLimit":1000,"closingDay":10,"dueDay":20}
                        """)
                .exchange()
                .expectStatus().isEqualTo(org.springframework.http.HttpStatus.PAYMENT_REQUIRED)
                .expectBody()
                .jsonPath("$.code").isEqualTo("PLAN_LIMIT_EXCEEDED")
                .jsonPath("$.feature").isEqualTo("cardsPerAccount")
                .jsonPath("$.limit").isEqualTo(1)
                .jsonPath("$.current").isEqualTo(1)
                .jsonPath("$.message").isEqualTo("Seu plano atual permite no máximo 1 cartão ativo por conta.");
    }
}
