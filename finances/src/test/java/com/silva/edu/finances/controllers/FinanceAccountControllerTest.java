package com.silva.edu.finances.controllers;

import com.silva.edu.finances.domain.dtos.request.CreateFinanceAccountRequest;
import com.silva.edu.finances.domain.dtos.request.UpdateFinanceAccountRequest;
import com.silva.edu.finances.domain.dtos.response.FinanceAccountResponse;
import com.silva.edu.finances.domain.enums.FinancialAccountType;
import com.silva.edu.finances.infra.exceptions.CustomExceptions;
import com.silva.edu.finances.infra.exceptions.GlobalExceptionsHandler;
import com.silva.edu.finances.services.FinanceAccountService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FinanceAccountControllerTest {

    @Mock
    private FinanceAccountService service;

    private RestTestClient client;

    @BeforeEach
    void setUp() {
        client = RestTestClient.bindToController(new FinanceAccountController(service))
                .configureServer(builder -> builder.setControllerAdvice(new GlobalExceptionsHandler()))
                .build();
    }

    private FinanceAccountResponse response(String id, String role) {
        return new FinanceAccountResponse(id, "Pessoal", FinancialAccountType.PF,
                BigDecimal.valueOf(100), BigDecimal.valueOf(150), "BRL", role);
    }

    @Test
    void listsAuthorizedAccounts() {
        when(service.listMine()).thenReturn(List.of(response("ACC-1", "OWNER")));

        client.get().uri("/accounts")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Authorized accounts found")
                .jsonPath("$.data[0].id").isEqualTo("ACC-1")
                .jsonPath("$.data[0].role").isEqualTo("OWNER")
                .jsonPath("$.data[0].currency").isEqualTo("BRL");
    }

    @Test
    void createsAccount() {
        when(service.create(any(CreateFinanceAccountRequest.class))).thenReturn(response("ACC-2", "OWNER"));

        client.post().uri("/accounts")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"name":"Pessoal","type":"PF","openingBalance":100.00}
                        """)
                .exchange()
                .expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Account created successfully")
                .jsonPath("$.data.id").isEqualTo("ACC-2");

        ArgumentCaptor<CreateFinanceAccountRequest> captor = ArgumentCaptor.forClass(CreateFinanceAccountRequest.class);
        verify(service).create(captor.capture());
        assertThat(captor.getValue().name()).isEqualTo("Pessoal");
        assertThat(captor.getValue().type()).isEqualTo(FinancialAccountType.PF);
        assertThat(captor.getValue().openingBalance()).isEqualByComparingTo(BigDecimal.valueOf(100));
    }

    @Test
    void updatesAccount() {
        when(service.update(eq("ACC-1"), any(UpdateFinanceAccountRequest.class)))
                .thenReturn(response("ACC-1", "OWNER"));

        client.put().uri("/accounts/ACC-1")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"name":"Atualizada","openingBalance":50.00}
                        """)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Account updated successfully")
                .jsonPath("$.data.id").isEqualTo("ACC-1");

        ArgumentCaptor<UpdateFinanceAccountRequest> captor = ArgumentCaptor.forClass(UpdateFinanceAccountRequest.class);
        verify(service).update(eq("ACC-1"), captor.capture());
        assertThat(captor.getValue().name()).isEqualTo("Atualizada");
        assertThat(captor.getValue().openingBalance()).isEqualByComparingTo(BigDecimal.valueOf(50));
    }

    @Test
    void findsAccountById() {
        when(service.get("ACC-1")).thenReturn(response("ACC-1", "MEMBER"));

        client.get().uri("/accounts/ACC-1")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Authorized account found")
                .jsonPath("$.data.role").isEqualTo("MEMBER");
    }

    @Test
    void rejectsInvalidCreatePayload() {
        client.post().uri("/accounts")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"name":"","type":"PF","openingBalance":10.00}
                        """)
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Invalid request");

        verify(service, never()).create(any());
    }

    @Test
    void returnsNotFoundWhenAccountIsOutOfScope() {
        when(service.get("missing"))
                .thenThrow(new CustomExceptions.EntityNotFoundException("FinanceAccount", "missing"));

        client.get().uri("/accounts/missing")
                .exchange()
                .expectStatus().isNotFound()
                .expectBody()
                .jsonPath("$.message").isEqualTo("FinanceAccount não encontrado: missing");
    }

    @Test
    void returnsForbiddenWhenNonOwnerTriesToEdit() {
        when(service.update(eq("ACC-1"), any(UpdateFinanceAccountRequest.class)))
                .thenThrow(new CustomExceptions.ForbiddenException("Only the account owner can edit the account"));

        client.put().uri("/accounts/ACC-1")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"name":"Outro"}
                        """)
                .exchange()
                .expectStatus().isForbidden()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Only the account owner can edit the account");
    }

    @Test
    void returns402PlanLimitExceededWhenCreatingAccountAbovePlanLimit() {
        when(service.create(any(CreateFinanceAccountRequest.class)))
                .thenThrow(new CustomExceptions.PlanLimitExceededException(
                        "accountsPf", 1, 1L, "Seu plano atual permite no máximo 1 conta PF."));

        client.post().uri("/accounts")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"name":"Pessoal","type":"PF","openingBalance":0}
                        """)
                .exchange()
                .expectStatus().isEqualTo(org.springframework.http.HttpStatus.PAYMENT_REQUIRED)
                .expectBody()
                .jsonPath("$.code").isEqualTo("PLAN_LIMIT_EXCEEDED")
                .jsonPath("$.feature").isEqualTo("accountsPf")
                .jsonPath("$.limit").isEqualTo(1)
                .jsonPath("$.current").isEqualTo(1)
                .jsonPath("$.message").isEqualTo("Seu plano atual permite no máximo 1 conta PF.");
    }
}
