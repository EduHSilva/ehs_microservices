package com.silva.edu.finances.controllers;

import com.silva.edu.finances.domain.dtos.request.InternalExpenseTransactionRequest;
import com.silva.edu.finances.domain.dtos.request.InternalIncomeTransactionRequest;
import com.silva.edu.finances.domain.dtos.response.CategoryResponseDTO;
import com.silva.edu.finances.domain.dtos.response.InternalFinanceAccountResponse;
import com.silva.edu.finances.domain.dtos.response.InternalDeleteTransactionResponse;
import com.silva.edu.finances.domain.dtos.response.InternalExpenseTransactionResponse;
import com.silva.edu.finances.domain.dtos.response.InternalIncomeTransactionResponse;
import com.silva.edu.finances.domain.enums.FinancialAccountType;
import com.silva.edu.finances.infra.exceptions.GlobalExceptionsHandler;
import com.silva.edu.finances.services.FinanceIntegrationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.client.RestTestClient;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InternalFinanceControllerTest {

    @Mock
    private FinanceIntegrationService service;

    private RestTestClient client;

    @BeforeEach
    void setUp() {
        InternalFinanceController controller = new InternalFinanceController(service);
        ReflectionTestUtils.setField(controller, "internalToken", "secret-token");
        client = RestTestClient.bindToController(controller)
                .configureServer(builder -> builder.setControllerAdvice(new GlobalExceptionsHandler()))
                .defaultHeader("Content-Type", "application/json")
                .build();
    }

    @Test
    void shouldListOwnedAccountsWithValidToken() {
        when(service.listOwnedAccounts()).thenReturn(List.of(
                new InternalFinanceAccountResponse("acc-1", "Empresa", FinancialAccountType.PJ, "BRL")));

        client.get().uri("/internal/finance/accounts")
                .header("X-Internal-Token", "secret-token")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Owned finance accounts retrieved")
                .jsonPath("$.data[0].id").isEqualTo("acc-1")
                .jsonPath("$.data[0].type").isEqualTo("PJ");

        verify(service).listOwnedAccounts();
    }

    @Test
    void shouldCreatePjAccountWith201() {
        when(service.createPjAccount("Minha PJ")).thenReturn(
                new InternalFinanceAccountResponse("acc-new", "Minha PJ", FinancialAccountType.PJ, "BRL"));

        client.post().uri("/internal/finance/accounts")
                .header("X-Internal-Token", "secret-token")
                .body("""
                        {"name":"Minha PJ"}
                        """)
                .exchange()
                .expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.data.id").isEqualTo("acc-new");

        verify(service).createPjAccount("Minha PJ");
    }

    @Test
    void shouldRejectInvalidCreateAccountBody() {
        client.post().uri("/internal/finance/accounts")
                .header("X-Internal-Token", "secret-token")
                .body("""
                        {"name":" "}
                        """)
                .exchange()
                .expectStatus().isBadRequest();

        verify(service, never()).createPjAccount(any());
    }

    @Test
    void shouldListIncomeCategories() {
        UUID id = UUID.randomUUID();
        CategoryResponseDTO category = new CategoryResponseDTO();
        category.setId(id);
        category.setTitle("Serviços");
        category.setColor("#0f0");
        category.setIncome(true);
        when(service.listIncomeCategories()).thenReturn(List.of(category));

        client.get().uri("/internal/finance/income-categories")
                .header("X-Internal-Token", "secret-token")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Income categories retrieved")
                .jsonPath("$.data[0].id").isEqualTo(id.toString());
    }

    @Test
    void shouldCreateIncomeTransaction() {
        UUID categoryId = UUID.randomUUID();
        UUID transactionId = UUID.randomUUID();
        when(service.createIncome(any())).thenReturn(
                new InternalIncomeTransactionResponse(transactionId, true));

        client.post().uri("/internal/finance/transactions/income")
                .header("X-Internal-Token", "secret-token")
                .body("""
                        {
                          "accountId":"acc-1",
                          "categoryId":"%s",
                          "value":25.50,
                          "title":"Orçamento Proposta",
                          "executionDate":"2026-01-09",
                          "importKey":"budget-1",
                          "importSource":"BUDGETS"
                        }
                        """.formatted(categoryId))
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Income transaction processed")
                .jsonPath("$.data.transactionId").isEqualTo(transactionId.toString())
                .jsonPath("$.data.created").isEqualTo(true);

        ArgumentCaptor<InternalIncomeTransactionRequest> captor =
                ArgumentCaptor.forClass(InternalIncomeTransactionRequest.class);
        verify(service).createIncome(captor.capture());
        assertThat(captor.getValue()).isEqualTo(new InternalIncomeTransactionRequest(
                "acc-1", categoryId, new BigDecimal("25.50"), "Orçamento Proposta",
                LocalDate.of(2026, 1, 9), "budget-1", "BUDGETS"));
    }

    @Test
    void shouldRejectInvalidIncomeBody() {
        client.post().uri("/internal/finance/transactions/income")
                .header("X-Internal-Token", "secret-token")
                .body("""
                        {"accountId":"acc-1","value":0,"title":" "}
                        """)
                .exchange()
                .expectStatus().isBadRequest();

        verify(service, never()).createIncome(any());
    }

    @Test
    void shouldListExpenseCategories() {
        UUID id = UUID.randomUUID();
        CategoryResponseDTO category = new CategoryResponseDTO();
        category.setId(id);
        category.setTitle("Mercado");
        category.setColor("#f00");
        category.setIncome(false);
        when(service.listExpenseCategories()).thenReturn(List.of(category));

        client.get().uri("/internal/finance/expense-categories")
                .header("X-Internal-Token", "secret-token")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Expense categories retrieved")
                .jsonPath("$.data[0].id").isEqualTo(id.toString())
                .jsonPath("$.data[0].income").isEqualTo(false);
    }

    @Test
    void shouldCreateExpenseTransaction() {
        UUID categoryId = UUID.randomUUID();
        UUID transactionId = UUID.randomUUID();
        when(service.createExpense(any())).thenReturn(
                new InternalExpenseTransactionResponse(transactionId, true));

        client.post().uri("/internal/finance/transactions/expense")
                .header("X-Internal-Token", "secret-token")
                .body("""
                        {
                          "accountId":"acc-pf",
                          "categoryId":"%s",
                          "value":123.45,
                          "title":"Compra mercado",
                          "executionDate":"2026-02-10",
                          "importKey":"shops-list-1",
                          "importSource":"SHOPS"
                        }
                        """.formatted(categoryId))
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Expense transaction processed")
                .jsonPath("$.data.transactionId").isEqualTo(transactionId.toString())
                .jsonPath("$.data.created").isEqualTo(true);

        ArgumentCaptor<InternalExpenseTransactionRequest> captor =
                ArgumentCaptor.forClass(InternalExpenseTransactionRequest.class);
        verify(service).createExpense(captor.capture());
        assertThat(captor.getValue()).isEqualTo(new InternalExpenseTransactionRequest(
                "acc-pf", categoryId, new BigDecimal("123.45"), "Compra mercado",
                LocalDate.of(2026, 2, 10), "shops-list-1", "SHOPS"));
    }

    @Test
    void shouldRejectInvalidExpenseBody() {
        client.post().uri("/internal/finance/transactions/expense")
                .header("X-Internal-Token", "secret-token")
                .body("""
                        {"accountId":"acc-pf","value":0,"title":" "}
                        """)
                .exchange()
                .expectStatus().isBadRequest();

        verify(service, never()).createExpense(any());
    }

    @Test
    void shouldDeleteExpenseTransaction() {
        when(service.deleteExpense("acc-pf", "shops-list-1"))
                .thenReturn(new InternalDeleteTransactionResponse(true));

        client.delete().uri("/internal/finance/transactions/expense?accountId=acc-pf&importKey=shops-list-1")
                .header("X-Internal-Token", "secret-token")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Expense transaction processed")
                .jsonPath("$.data.deleted").isEqualTo(true);

        verify(service).deleteExpense("acc-pf", "shops-list-1");
    }

    @Test
    void shouldRejectMissingOrInvalidTokenOnAllEndpoints() {
        client.get().uri("/internal/finance/accounts")
                .exchange()
                .expectStatus().isForbidden()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Invalid internal token");

        client.get().uri("/internal/finance/accounts")
                .header("X-Internal-Token", "wrong-token")
                .exchange()
                .expectStatus().isForbidden();

        client.post().uri("/internal/finance/accounts")
                .header("X-Internal-Token", "wrong-token")
                .body("""
                        {"name":"PJ"}
                        """)
                .exchange()
                .expectStatus().isForbidden();

        client.get().uri("/internal/finance/income-categories")
                .header("X-Internal-Token", "wrong-token")
                .exchange()
                .expectStatus().isForbidden();

        client.post().uri("/internal/finance/transactions/income")
                .header("X-Internal-Token", "wrong-token")
                .body("""
                        {
                          "accountId":"acc-1",
                          "categoryId":"%s",
                          "value":10,
                          "title":"T",
                          "executionDate":"2026-01-09",
                          "importKey":"k"
                        }
                        """.formatted(UUID.randomUUID()))
                .exchange()
                .expectStatus().isForbidden();

        client.get().uri("/internal/finance/expense-categories")
                .header("X-Internal-Token", "wrong-token")
                .exchange()
                .expectStatus().isForbidden();

        client.post().uri("/internal/finance/transactions/expense")
                .header("X-Internal-Token", "wrong-token")
                .body("""
                        {
                          "accountId":"acc-pf",
                          "categoryId":"%s",
                          "value":10,
                          "title":"T",
                          "executionDate":"2026-02-10",
                          "importKey":"k"
                        }
                        """.formatted(UUID.randomUUID()))
                .exchange()
                .expectStatus().isForbidden();

        client.delete().uri("/internal/finance/transactions/expense?accountId=acc-pf&importKey=k")
                .header("X-Internal-Token", "wrong-token")
                .exchange()
                .expectStatus().isForbidden();

        verify(service, never()).listOwnedAccounts();
        verify(service, never()).createPjAccount(any());
        verify(service, never()).listIncomeCategories();
        verify(service, never()).listExpenseCategories();
        verify(service, never()).createIncome(any());
        verify(service, never()).createExpense(any());
        verify(service, never()).deleteExpense(any(), any());
    }

    @Test
    void shouldRejectWhenInternalTokenIsNotConfigured() {
        InternalFinanceController controller = new InternalFinanceController(service);
        RestTestClient unconfigured = RestTestClient.bindToController(controller)
                .configureServer(builder -> builder.setControllerAdvice(new GlobalExceptionsHandler()))
                .build();

        unconfigured.get().uri("/internal/finance/accounts")
                .header("X-Internal-Token", "anything")
                .exchange()
                .expectStatus().isForbidden();
    }
}
