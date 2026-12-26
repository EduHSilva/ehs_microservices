package com.silva.edu.finances.controllers;

import com.silva.edu.finances.domain.dtos.request.AddTransactionRequestDTO;
import com.silva.edu.finances.domain.dtos.request.ReviewImportedTransactionRequest;
import com.silva.edu.finances.domain.dtos.request.StatementImportRequest;
import com.silva.edu.finances.domain.dtos.request.UpdateTransactionRequestDTO;
import com.silva.edu.finances.domain.dtos.response.StatementImportPreviewResponse;
import com.silva.edu.finances.domain.dtos.response.StatementImportResultResponse;
import com.silva.edu.finances.domain.dtos.response.TransactionImportAuditResponse;
import com.silva.edu.finances.domain.dtos.response.TransactionResponseDTO;
import com.silva.edu.finances.domain.enums.TransactionStatus;
import com.silva.edu.finances.infra.exceptions.CustomExceptions;
import com.silva.edu.finances.infra.exceptions.GlobalExceptionsHandler;
import com.silva.edu.finances.services.StatementImportService;
import com.silva.edu.finances.services.TransactionService;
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
import java.time.Instant;
import java.time.LocalDate;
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
class TransactionControllerTest {

    @Mock
    private TransactionService service;

    @Mock
    private StatementImportService importService;

    private RestTestClient client;

    @BeforeEach
    void setUp() {
        client = RestTestClient.bindToController(new TransactionController(service, importService))
                .configureServer(builder -> builder.setControllerAdvice(new GlobalExceptionsHandler()))
                .build();
    }

    private TransactionResponseDTO dto(UUID id, String title) {
        TransactionResponseDTO dto = new TransactionResponseDTO();
        dto.setId(id);
        dto.setTitle(title);
        dto.setValue(BigDecimal.valueOf(25));
        dto.setStatus(TransactionStatus.OK);
        dto.setAccountId("ACC-1");
        return dto;
    }

    @Test
    void listsTransactionsPaged() {
        UUID id = UUID.randomUUID();
        when(service.findAll(0, 10, "ACC-1")).thenReturn(new PageImpl<>(List.of(dto(id, "Mercado")),
                PageRequest.of(0, 10), 1));

        client.get().uri("/transactions?accountId=ACC-1")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Find all transactions successfully")
                .jsonPath("$.data.items[0].title").isEqualTo("Mercado")
                .jsonPath("$.links.self").isEqualTo("/transactions?page=0&size=10");
    }

    @Test
    void findsTransactionById() {
        UUID id = UUID.randomUUID();
        when(service.findById(id)).thenReturn(dto(id, "Mercado"));

        client.get().uri("/transactions/{id}", id)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Transaction find successfully")
                .jsonPath("$.data.id").isEqualTo(id.toString())
                .jsonPath("$.links.self").isEqualTo("/transactions/" + id);
    }

    @Test
    void savesTransaction() {
        UUID id = UUID.randomUUID();
        when(service.save(any(AddTransactionRequestDTO.class))).thenReturn(dto(id, "Compra"));

        client.post().uri("/transactions")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"income":false,"value":25.00,"title":"Compra","executionDate":1762776000000,"accountId":"ACC-1"}
                        """)
                .exchange()
                .expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Transaction successfully saved")
                .jsonPath("$.data.id").isEqualTo(id.toString());

        ArgumentCaptor<AddTransactionRequestDTO> captor = ArgumentCaptor.forClass(AddTransactionRequestDTO.class);
        verify(service).save(captor.capture());
        assertThat(captor.getValue().title()).isEqualTo("Compra");
        assertThat(captor.getValue().value()).isEqualByComparingTo(BigDecimal.valueOf(25));
        assertThat(captor.getValue().executionDate()).isEqualTo(new java.util.Date(1762776000000L));
        assertThat(captor.getValue().accountId()).isEqualTo("ACC-1");
    }

    @Test
    void rejectsInvalidTransactionPayload() {
        client.post().uri("/transactions")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"income":false,"value":0,"title":"","executionDate":1762776000000}
                        """)
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Invalid request");

        verify(service, never()).save(any());
    }

    @Test
    void updatesTransaction() {
        UUID id = UUID.randomUUID();
        when(service.update(eq(id), any(UpdateTransactionRequestDTO.class))).thenReturn(dto(id, "Atualizada"));

        client.put().uri("/transactions/{id}", id)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"value":30.00,"title":"Atualizada","income":true,"status":"OK","clearCreditCard":true}
                        """)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Transaction successfully updated")
                .jsonPath("$.data.title").isEqualTo("Atualizada");

        ArgumentCaptor<UpdateTransactionRequestDTO> captor = ArgumentCaptor.forClass(UpdateTransactionRequestDTO.class);
        verify(service).update(eq(id), captor.capture());
        assertThat(captor.getValue().value()).isEqualByComparingTo(BigDecimal.valueOf(30));
        assertThat(captor.getValue().clearCreditCard()).isTrue();
        assertThat(captor.getValue().income()).isTrue();
    }

    @Test
    void rejectsInvalidTransactionUpdate() {
        UUID id = UUID.randomUUID();
        client.put().uri("/transactions/{id}", id)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"value":0,"title":"Atualizada"}
                        """)
                .exchange()
                .expectStatus().isBadRequest();

        verify(service, never()).update(any(), any());
    }

    @Test
    void deletesTransaction() {
        UUID id = UUID.randomUUID();

        client.delete().uri("/transactions/{id}", id)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Transaction successfully deleted");

        verify(service).delete(id);
    }

    @Test
    void returnsNotFoundForUnknownTransaction() {
        UUID id = UUID.randomUUID();
        when(service.findById(id)).thenThrow(new CustomExceptions.EntityNotFoundException("Transaction", id));

        client.get().uri("/transactions/{id}", id)
                .exchange()
                .expectStatus().isNotFound()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Transaction não encontrado: " + id);
    }

    @Test
    void confirmsTransactionWithoutBody() {
        UUID id = UUID.randomUUID();
        when(service.confirm(eq(id), isNull())).thenReturn(dto(id, "Confirmada"));

        client.post().uri("/transactions/{id}/confirm", id)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Transaction confirmed successfully")
                .jsonPath("$.data.title").isEqualTo("Confirmada");

        verify(service).confirm(eq(id), isNull());
    }

    @Test
    void confirmsTransactionWithValue() {
        UUID id = UUID.randomUUID();
        when(service.confirm(eq(id), eq(new BigDecimal("15.00")))).thenReturn(dto(id, "Confirmada"));

        client.post().uri("/transactions/{id}/confirm", id)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"value":15.00}
                        """)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Transaction confirmed successfully");

        verify(service).confirm(eq(id), eq(new BigDecimal("15.00")));
    }

    @Test
    void previewsStatementImport() {
        when(importService.preview(any(StatementImportRequest.class))).thenReturn(
                new StatementImportPreviewResponse(List.of(new StatementImportPreviewResponse.Line(1, "key-1",
                        "Padaria", BigDecimal.valueOf(10), false, LocalDate.of(2026, 11, 10), false)), 1, 0));

        client.post().uri("/transactions/import/preview")
                .contentType(MediaType.APPLICATION_JSON)
                .body(importBody())
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Statement preview generated")
                .jsonPath("$.data.importable").isEqualTo(1)
                .jsonPath("$.data.duplicates").isEqualTo(0)
                .jsonPath("$.data.lines[0].description").isEqualTo("Padaria");
    }

    @Test
    void confirmsStatementImport() {
        when(importService.confirm(any(StatementImportRequest.class)))
                .thenReturn(new StatementImportResultResponse(2, 1));

        client.post().uri("/transactions/import/confirm")
                .contentType(MediaType.APPLICATION_JSON)
                .body(importBody())
                .exchange()
                .expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Statement import processed")
                .jsonPath("$.data.imported").isEqualTo(2)
                .jsonPath("$.data.duplicates").isEqualTo(1);
    }

    @Test
    void rejectsInvalidStatementImport() {
        client.post().uri("/transactions/import/preview")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"accountId":"ACC-1","source":"csv","lines":[]}
                        """)
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Invalid request");

        verify(importService, never()).preview(any());
    }

    @Test
    void reviewsImportedTransactionApproved() {
        UUID id = UUID.randomUUID();
        when(importService.review(eq(id), any(ReviewImportedTransactionRequest.class))).thenReturn(dto(id, "Aprovada"));

        client.put().uri("/transactions/{id}/review", id)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"approved":true,"categoryId":"%s"}
                        """.formatted(UUID.randomUUID()))
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Imported transaction reviewed")
                .jsonPath("$.data.title").isEqualTo("Aprovada");

        ArgumentCaptor<ReviewImportedTransactionRequest> captor = ArgumentCaptor.forClass(ReviewImportedTransactionRequest.class);
        verify(importService).review(eq(id), captor.capture());
        assertThat(captor.getValue().approved()).isTrue();
    }

    @Test
    void reviewsImportedTransactionDiscarded() {
        UUID id = UUID.randomUUID();
        when(importService.review(eq(id), any(ReviewImportedTransactionRequest.class))).thenReturn(null);

        client.put().uri("/transactions/{id}/review", id)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"approved":false}
                        """)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Imported transaction discarded")
                .jsonPath("$.data").isEmpty();
    }

    @Test
    void rejectsReviewWithoutApprovedFlag() {
        UUID id = UUID.randomUUID();
        client.put().uri("/transactions/{id}/review", id)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"categoryId":"%s"}
                        """.formatted(UUID.randomUUID()))
                .exchange()
                .expectStatus().isBadRequest();

        verify(importService, never()).review(any(), any());
    }

    @Test
    void listsImportAudit() {
        UUID transactionId = UUID.randomUUID();
        UUID auditId = UUID.randomUUID();
        when(importService.audit(transactionId)).thenReturn(List.of(
                new TransactionImportAuditResponse(auditId, transactionId, "IMPORTED",
                        Instant.parse("2026-11-10T12:00:00Z"))));

        client.get().uri("/transactions/{id}/import-audit", transactionId)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Import audit found")
                .jsonPath("$.data[0].event").isEqualTo("IMPORTED")
                .jsonPath("$.data[0].transactionId").isEqualTo(transactionId.toString());
    }

    private String importBody() {
        return """
                {
                  "accountId":"ACC-1",
                  "source":"csv",
                  "lines":[
                    {"description":"Padaria","amount":10.00,"income":false,"date":"2026-11-10"}
                  ]
                }
                """;
    }

    @Test
    void returns402PlanLimitExceededOnImportPreview() {
        when(importService.preview(any(StatementImportRequest.class)))
                .thenThrow(new CustomExceptions.PlanLimitExceededException(
                        "statementImport", 0, null, "Importação disponível apenas no plano pago."));

        client.post().uri("/transactions/import/preview")
                .contentType(MediaType.APPLICATION_JSON)
                .body(importBody())
                .exchange()
                .expectStatus().isEqualTo(org.springframework.http.HttpStatus.PAYMENT_REQUIRED)
                .expectBody()
                .jsonPath("$.code").isEqualTo("PLAN_LIMIT_EXCEEDED")
                .jsonPath("$.feature").isEqualTo("statementImport")
                .jsonPath("$.limit").isEqualTo(0)
                .jsonPath("$.current").isEmpty()
                .jsonPath("$.message").isEqualTo("Importação disponível apenas no plano pago.");
    }

    @Test
    void returns402PlanLimitExceededOnImportConfirm() {
        when(importService.confirm(any(StatementImportRequest.class)))
                .thenThrow(new CustomExceptions.PlanLimitExceededException(
                        "statementImport", 0, null, "Importação disponível apenas no plano pago."));

        client.post().uri("/transactions/import/confirm")
                .contentType(MediaType.APPLICATION_JSON)
                .body(importBody())
                .exchange()
                .expectStatus().isEqualTo(org.springframework.http.HttpStatus.PAYMENT_REQUIRED)
                .expectBody()
                .jsonPath("$.code").isEqualTo("PLAN_LIMIT_EXCEEDED")
                .jsonPath("$.feature").isEqualTo("statementImport")
                .jsonPath("$.limit").isEqualTo(0)
                .jsonPath("$.current").isEmpty();
    }
}
