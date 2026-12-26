package com.edu.silva.budgets.controllers;

import com.edu.silva.budgets.domain.dtos.ItemDTO;
import com.edu.silva.budgets.domain.dtos.requests.NewBudgetRequestDTO;
import com.edu.silva.budgets.domain.dtos.requests.PublicBudgetDecisionRequestDTO;
import com.edu.silva.budgets.domain.dtos.requests.UpdateBudgetRequestDTO;
import com.edu.silva.budgets.domain.dtos.responses.BudgetResponseDTO;
import com.edu.silva.budgets.domain.enums.BudgetStatus;
import com.edu.silva.budgets.infra.exceptions.CustomExceptions;
import com.edu.silva.budgets.infra.exceptions.GlobalExceptionsHandler;
import com.edu.silva.budgets.services.BudgetService;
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
class BudgetControllerTest {

    private RestTestClient client;

    @Mock
    private BudgetService service;

    @BeforeEach
    void setUp() {
        client = RestTestClient.bindToController(new BudgetController(service))
                .configureServer(builder -> builder.setControllerAdvice(new GlobalExceptionsHandler()))
                .defaultHeader("Content-Type", "application/json")
                .build();
    }

    private BudgetResponseDTO budgetDto(UUID id, BudgetStatus status) {
        BudgetResponseDTO dto = new BudgetResponseDTO();
        dto.setId(id);
        dto.setTitle("Orçamento");
        dto.setDescription("Descrição");
        dto.setStatus(status);
        dto.setClientName("Cliente");
        dto.setClient(UUID.randomUUID().toString());
        dto.setApprovalToken(UUID.randomUUID());
        dto.setItems(List.of());
        dto.setTotal(0);
        return dto;
    }

    private BudgetResponseDTO paymentDto(UUID id, BudgetStatus status) {
        BudgetResponseDTO dto = budgetDto(id, status);
        dto.setPaymentStatus(com.edu.silva.budgets.domain.enums.PaymentStatus.PENDING);
        dto.setPaymentUrl("https://checkout.stripe.com/c/pay/plink_123");
        dto.setPaymentLinkId("plink_123");
        dto.setPaidAt(null);
        return dto;
    }

    @Test
    void shouldListBudgetsWithPaginationLinks() {
        UUID id = UUID.randomUUID();
        Page<BudgetResponseDTO> page =
                new PageImpl<>(List.of(budgetDto(id, BudgetStatus.WAITING)), PageRequest.of(0, 10), 1);
        when(service.findAll(0, 10, null, null, null)).thenReturn(page);

        client.get()
                .uri("/budgets")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Find all budgets successfully")
                .jsonPath("$.data.total").isEqualTo(1)
                .jsonPath("$.data.page").isEqualTo(0)
                .jsonPath("$.data.size").isEqualTo(10)
                .jsonPath("$.data.items[0].title").isEqualTo("Orçamento")
                .jsonPath("$.links.self").isEqualTo("/budgets/budgets?page=0&size=10");
    }

    @Test
    void shouldForwardFiltersAndPaginationToService() {
        UUID id = UUID.randomUUID();
        Page<BudgetResponseDTO> page =
                new PageImpl<>(List.of(budgetDto(id, BudgetStatus.APPROVED)), PageRequest.of(1, 5), 6);
        when(service.findAll(1, 5, "Orc", "APPROVED", "PENDING")).thenReturn(page);

        client.get()
                .uri("/budgets?page=1&size=5&title=Orc&status=APPROVED&paymentStatus=PENDING")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.data.page").isEqualTo(1)
                .jsonPath("$.data.size").isEqualTo(5)
                .jsonPath("$.links.prev").isEqualTo("/budgets/budgets?page=0&size=5");

        verify(service).findAll(1, 5, "Orc", "APPROVED", "PENDING");
    }

    @Test
    void shouldCreateBudget() {
        UUID id = UUID.randomUUID();
        UUID clientId = UUID.randomUUID();
        NewBudgetRequestDTO request = new NewBudgetRequestDTO(
                "Proposta",
                clientId,
                1,
                "Descrição",
                List.of(new ItemDTO(null, "Item", "Detalhe", 2, 10.0, 0)),
                "Termos",
                "Observações"
        );
        BudgetResponseDTO saved = budgetDto(id, BudgetStatus.DRAFT);
        when(service.save(any(NewBudgetRequestDTO.class))).thenReturn(saved);

        client.post()
                .uri("/budgets")
                .body(request)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Budget successfully saved")
                .jsonPath("$.data.id").isEqualTo(id.toString())
                .jsonPath("$.links.self").isEqualTo("/budgets/budgets/" + id);

        ArgumentCaptor<NewBudgetRequestDTO> captor = ArgumentCaptor.forClass(NewBudgetRequestDTO.class);
        verify(service).save(captor.capture());
        assertThat(captor.getValue().title()).isEqualTo("Proposta");
        assertThat(captor.getValue().client()).isEqualTo(clientId);
        assertThat(captor.getValue().items()).hasSize(1);
    }

    @Test
    void shouldReturnBadRequestWhenCreatingInvalidBudget() {
        NewBudgetRequestDTO request = new NewBudgetRequestDTO(
                "", UUID.randomUUID(), 0, "", List.of(), null, null);

        client.post()
                .uri("/budgets")
                .body(request)
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.message").value(String.class, message ->
                        assertThat(message).contains("title", "description", "items"));
    }

    @Test
    void shouldFindBudgetById() {
        UUID id = UUID.randomUUID();
        when(service.findById(id)).thenReturn(budgetDto(id, BudgetStatus.WAITING));

        client.get()
                .uri("/budgets/" + id)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Budget successfully retrieved")
                .jsonPath("$.data.id").isEqualTo(id.toString())
                .jsonPath("$.links.self").isEqualTo("/budgets/budgets/" + id);

        verify(service).findById(id);
    }

    @Test
    void shouldDeleteBudget() {
        UUID id = UUID.randomUUID();

        client.delete()
                .uri("/budgets/" + id)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Budget successfully deleted");

        verify(service).delete(id);
    }

    @Test
    void shouldGeneratePaymentLink() {
        UUID id = UUID.randomUUID();
        when(service.createPaymentLink(id)).thenReturn(paymentDto(id, BudgetStatus.APPROVED));

        client.post()
                .uri("/budgets/" + id + "/payment-link")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Payment link successfully generated")
                .jsonPath("$.data.id").isEqualTo(id.toString())
                .jsonPath("$.data.paymentStatus").isEqualTo("PENDING")
                .jsonPath("$.data.paymentUrl").isEqualTo("https://checkout.stripe.com/c/pay/plink_123")
                .jsonPath("$.data.paymentLinkId").isEqualTo("plink_123");

        verify(service).createPaymentLink(id);
    }

    @Test
    void shouldReturnConflictWhenPaymentLinkIsNotAllowed() {
        UUID id = UUID.randomUUID();
        when(service.createPaymentLink(id))
                .thenThrow(new CustomExceptions.ConflictException("Orçamento já pago"));

        client.post()
                .uri("/budgets/" + id + "/payment-link")
                .exchange()
                .expectStatus().isEqualTo(409)
                .expectBody()
                .jsonPath("$.message").isEqualTo("Orçamento já pago");
    }

    @Test
    void shouldReturnBadGatewayWhenPaymentsServiceFails() {
        UUID id = UUID.randomUUID();
        when(service.createPaymentLink(id))
                .thenThrow(new CustomExceptions.PaymentIntegrationException(502, "Falha ao gerar link de pagamento"));

        client.post()
                .uri("/budgets/" + id + "/payment-link")
                .exchange()
                .expectStatus().isEqualTo(502)
                .expectBody()
                .jsonPath("$.message").isEqualTo("Falha ao gerar link de pagamento");
    }

    @Test
    void shouldRetryFinanceSync() {
        UUID id = UUID.randomUUID();
        BudgetResponseDTO dto = paymentDto(id, BudgetStatus.APPROVED);
        dto.setPaymentStatus(com.edu.silva.budgets.domain.enums.PaymentStatus.PAID);
        dto.setFinanceSyncStatus(com.edu.silva.budgets.domain.enums.FinanceSyncStatus.SYNCED);
        dto.setFinanceTransactionId(UUID.randomUUID());
        when(service.retryFinanceSync(id)).thenReturn(dto);

        client.post()
                .uri("/budgets/" + id + "/finance-sync/retry")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Finance sync retried")
                .jsonPath("$.data.financeSyncStatus").isEqualTo("SYNCED")
                .jsonPath("$.data.financeTransactionId")
                .isEqualTo(dto.getFinanceTransactionId().toString());

        verify(service).retryFinanceSync(id);
    }

    @Test
    void shouldRegenerateApprovalToken() {
        UUID id = UUID.randomUUID();
        BudgetResponseDTO dto = budgetDto(id, BudgetStatus.WAITING);
        dto.setApprovalTokenExpiresAt(java.time.Instant.parse("2026-12-30T12:00:00Z"));
        when(service.regenerateApprovalToken(id)).thenReturn(dto);

        client.post()
                .uri("/budgets/" + id + "/approval-token/regenerate")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Approval token successfully regenerated")
                .jsonPath("$.data.id").isEqualTo(id.toString())
                .jsonPath("$.data.approvalTokenExpiresAt").isEqualTo("2026-12-30T12:00:00Z");

        verify(service).regenerateApprovalToken(id);
    }

    @Test
    void shouldReturnGoneWhenPublicLinkIsExpired() {
        UUID token = UUID.randomUUID();
        when(service.findByApprovalToken(token))
                .thenThrow(new CustomExceptions.GoneException("Link público expirado"));

        client.get()
                .uri("/budgets/public/" + token)
                .exchange()
                .expectStatus().isEqualTo(410)
                .expectBody()
                .jsonPath("$.message").isEqualTo("Link público expirado");
    }

    @Test
    void shouldUpdateBudget() {
        UUID id = UUID.randomUUID();
        UpdateBudgetRequestDTO request = new UpdateBudgetRequestDTO(
                "Orçamento", "Descrição", 1, List.of(), null, null, BudgetStatus.APPROVED, 2);
        when(service.update(id, request)).thenReturn(budgetDto(id, BudgetStatus.APPROVED));

        client.put()
                .uri("/budgets/" + id)
                .body(request)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Budget successfully saved")
                .jsonPath("$.data.status").isEqualTo("APPROVED")
                .jsonPath("$.links.edit").isEqualTo("/budgets/budgets/" + id);

        verify(service).update(id, request);
    }

    @Test
    void shouldReturnNotFoundWhenBudgetDoesNotExist() {
        UUID id = UUID.randomUUID();
        when(service.findById(id))
                .thenThrow(new CustomExceptions.EntityNotFoundException("Budget", id));

        client.get()
                .uri("/budgets/" + id)
                .exchange()
                .expectStatus().isNotFound()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Budget não encontrado: " + id);
    }

    @Test
    void shouldGetBudgetByPublicApprovalToken() {
        UUID token = UUID.randomUUID();
        when(service.findByApprovalToken(token))
                .thenReturn(paymentDto(UUID.randomUUID(), BudgetStatus.WAITING));

        client.get()
                .uri("/budgets/public/" + token)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Budget successfully retrieved")
                .jsonPath("$.data.status").isEqualTo("WAITING")
                .jsonPath("$.data.paymentStatus").isEqualTo("PENDING")
                .jsonPath("$.data.paymentUrl").isEqualTo("https://checkout.stripe.com/c/pay/plink_123")
                .jsonPath("$.data.paymentLinkId").isEqualTo("plink_123");

        verify(service).findByApprovalToken(token);
    }

    @Test
    void shouldExposePaidFieldsInPublicDecisionResponse() {
        UUID token = UUID.randomUUID();
        PublicBudgetDecisionRequestDTO request = new PublicBudgetDecisionRequestDTO(BudgetStatus.APPROVED);
        BudgetResponseDTO dto = paymentDto(UUID.randomUUID(), BudgetStatus.APPROVED);
        dto.setPaymentStatus(com.edu.silva.budgets.domain.enums.PaymentStatus.PAID);
        dto.setPaidAt(java.time.Instant.parse("2026-01-10T12:00:00Z"));
        when(service.decideByApprovalToken(token, BudgetStatus.APPROVED)).thenReturn(dto);

        client.post()
                .uri("/budgets/public/" + token + "/decision")
                .body(request)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.data.paymentStatus").isEqualTo("PAID")
                .jsonPath("$.data.paymentUrl").isEqualTo("https://checkout.stripe.com/c/pay/plink_123")
                .jsonPath("$.data.paidAt").isEqualTo("2026-01-10T12:00:00Z");
    }

    @Test
    void shouldApplyPublicDecision() {
        UUID token = UUID.randomUUID();
        PublicBudgetDecisionRequestDTO request = new PublicBudgetDecisionRequestDTO(BudgetStatus.APPROVED);
        when(service.decideByApprovalToken(token, BudgetStatus.APPROVED))
                .thenReturn(budgetDto(UUID.randomUUID(), BudgetStatus.APPROVED));

        client.post()
                .uri("/budgets/public/" + token + "/decision")
                .body(request)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Budget decision successfully saved")
                .jsonPath("$.data.status").isEqualTo("APPROVED");

        verify(service).decideByApprovalToken(token, BudgetStatus.APPROVED);
    }

    @Test
    void shouldRejectInvalidPublicDecision() {
        UUID token = UUID.randomUUID();
        PublicBudgetDecisionRequestDTO request = new PublicBudgetDecisionRequestDTO(BudgetStatus.WORKING);
        when(service.decideByApprovalToken(token, BudgetStatus.WORKING))
                .thenThrow(new CustomExceptions.InvalidStatusException("Decisão pública inválida: WORKING"));

        client.post()
                .uri("/budgets/public/" + token + "/decision")
                .body(request)
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Decisão pública inválida: WORKING");
    }

    @Test
    void shouldValidatePublicDecisionBody() {
        UUID token = UUID.randomUUID();
        PublicBudgetDecisionRequestDTO request = new PublicBudgetDecisionRequestDTO(null);

        client.post()
                .uri("/budgets/public/" + token + "/decision")
                .body(request)
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.message").value(String.class, message ->
                        assertThat(message).contains("status"));
    }
}
