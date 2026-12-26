package com.edu.silva.budgets.services;

import com.edu.silva.budgets.client.CreatePaymentLinkCommand;
import com.edu.silva.budgets.client.PaymentLinkResult;
import com.edu.silva.budgets.client.PaymentsClient;
import com.edu.silva.budgets.domain.dtos.requests.InternalPaymentStatusRequestDTO;
import com.edu.silva.budgets.domain.dtos.requests.UpdateBudgetRequestDTO;
import com.edu.silva.budgets.domain.dtos.responses.BudgetResponseDTO;
import com.edu.silva.budgets.domain.entities.Budget;
import com.edu.silva.budgets.domain.entities.Client;
import com.edu.silva.budgets.domain.entities.Item;
import com.edu.silva.budgets.domain.enums.BudgetStatus;
import com.edu.silva.budgets.domain.enums.PaymentStatus;
import com.edu.silva.budgets.infra.config.TenantFilter;
import com.edu.silva.budgets.infra.config.UserContext;
import com.edu.silva.budgets.infra.exceptions.CustomExceptions;
import com.edu.silva.budgets.repositories.BudgetRepository;
import com.edu.silva.budgets.repositories.ClientRepository;
import com.edu.silva.budgets.services.impl.BudgetServiceImpl;
import com.edu.silva.common.enums.Status;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BudgetServiceImplPaymentTest {

    @Mock
    private BudgetRepository repository;
    @Mock
    private ClientRepository clientRepository;
    @Mock
    private TenantFilter tenantFilter;
    @Mock
    private PaymentsClient paymentsClient;
    @Mock
    private BudgetFinanceSyncService financeSyncService;

    private BudgetServiceImpl service;
    private UUID userId;
    private UUID budgetId;
    private UUID approvalToken;
    private UUID clientId;
    private Client client;
    private Budget budget;

    @BeforeEach
    void setUp() {
        service = new BudgetServiceImpl(
                repository, clientRepository, tenantFilter, paymentsClient, financeSyncService,
                "https://app.example.com", "/app/budgets/approval/", 30);
        userId = UUID.randomUUID();
        budgetId = UUID.randomUUID();
        approvalToken = UUID.randomUUID();
        clientId = UUID.randomUUID();
        UserContext.setUser(userId);

        client = new Client();
        client.setId(clientId);
        client.setName("Cliente Teste");
        client.setEmail("cliente@example.com");
        client.setUserId(userId);

        budget = new Budget();
        budget.setId(budgetId);
        budget.setUserId(userId);
        budget.setClient(client);
        budget.setTitle("Proposta Comercial");
        budget.setStatus(BudgetStatus.APPROVED);
        budget.setApprovalToken(approvalToken);
        addItem(budget, 2, 10.0);
        addItem(budget, 1, 5.5);
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    private void addItem(Budget budget, int quantity, double price) {
        Item item = new Item();
        item.setId(UUID.randomUUID());
        item.setName("Item");
        item.setQuantity(quantity);
        item.setPriceUn(price);
        item.setStatus(Status.ACTIVE);
        budget.getItems().add(item);
    }

    private void stubFound(Budget target) {
        when(repository.findByIdAndUserId(budgetId, userId)).thenReturn(Optional.of(target));
    }

    private void stubCreateSuccess() {
        when(paymentsClient.createPaymentLink(any()))
                .thenReturn(new PaymentLinkResult(
                        "internal-id", "plink_123", "https://checkout.stripe.com/c/pay/plink_123",
                        2550L, "ACTIVE"));
        when(repository.save(any(Budget.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void shouldCreatePaymentLinkForApprovedBudgetAndPersistPaymentFields() {
        stubFound(budget);
        stubCreateSuccess();

        BudgetResponseDTO response = service.createPaymentLink(budgetId);

        ArgumentCaptor<CreatePaymentLinkCommand> captor =
                ArgumentCaptor.forClass(CreatePaymentLinkCommand.class);
        verify(paymentsClient).createPaymentLink(captor.capture());
        CreatePaymentLinkCommand command = captor.getValue();
        assertThat(command.budgetId()).isEqualTo(budgetId);
        assertThat(command.userId()).isEqualTo(userId);
        assertThat(command.approvalToken()).isEqualTo(approvalToken);
        assertThat(command.clientName()).isEqualTo("Cliente Teste");
        assertThat(command.clientEmail()).isEqualTo("cliente@example.com");
        assertThat(command.amountCents()).isEqualTo(2550L);
        assertThat(command.currency()).isEqualTo("BRL");
        assertThat(command.description()).isEqualTo("Proposta Comercial");
        assertThat(command.returnUrl())
                .isEqualTo("https://app.example.com/app/budgets/approval/" + approvalToken);

        verify(tenantFilter).apply();
        verify(repository).save(budget);
        assertThat(budget.getPaymentStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(budget.getPaymentUrl()).isEqualTo("https://checkout.stripe.com/c/pay/plink_123");
        assertThat(budget.getPaymentLinkId()).isEqualTo("plink_123");
        assertThat(budget.getPaymentAmountCents()).isEqualTo(2550L);
        assertThat(budget.getPaymentBaseAmountCents()).isEqualTo(2550L);
        assertThat(budget.getPaymentFeeAmountCents()).isZero();
        assertThat(budget.getPaidAt()).isNull();

        assertThat(response.getPaymentStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(response.getPaymentUrl()).isEqualTo("https://checkout.stripe.com/c/pay/plink_123");
        assertThat(response.getPaymentLinkId()).isEqualTo("plink_123");
        assertThat(response.getPaidAt()).isNull();
        assertThat(response.getTotal()).isEqualTo(25.5);
        assertThat(response.getStatus()).isEqualTo(BudgetStatus.APPROVED);
    }

    @Test
    void shouldPersistGrossedUpTotalAndFeeFromPayments() {
        stubFound(budget);
        when(paymentsClient.createPaymentLink(any()))
                .thenReturn(new PaymentLinkResult(
                        "internal-id", "plink_fee", "https://checkout.stripe.com/c/pay/plink_fee",
                        2655L, 2550L, 105L, "ACTIVE"));
        when(repository.save(any(Budget.class))).thenAnswer(invocation -> invocation.getArgument(0));

        BudgetResponseDTO response = service.createPaymentLink(budgetId);

        assertThat(budget.getPaymentAmountCents()).isEqualTo(2655L);
        assertThat(budget.getPaymentBaseAmountCents()).isEqualTo(2550L);
        assertThat(budget.getPaymentFeeAmountCents()).isEqualTo(105L);
        assertThat(response.getPaymentAmountCents()).isEqualTo(2655L);
        assertThat(response.getPaymentBaseAmountCents()).isEqualTo(2550L);
        assertThat(response.getPaymentFeeAmountCents()).isEqualTo(105L);
    }

    @Test
    void shouldRejectInconsistentSplitFromPayments() {
        stubFound(budget);
        when(paymentsClient.createPaymentLink(any()))
                .thenReturn(new PaymentLinkResult(
                        "internal-id", "plink_bad", "https://checkout.stripe.com/c/pay/plink_bad",
                        2655L, 2550L, 100L, "ACTIVE"));

        assertThatThrownBy(() -> service.createPaymentLink(budgetId))
                .isInstanceOf(CustomExceptions.PaymentIntegrationException.class)
                .extracting(ex -> ((CustomExceptions.PaymentIntegrationException) ex).getStatus())
                .isEqualTo(502);
        assertThat(budget.getPaymentStatus()).isEqualTo(PaymentStatus.NONE);
        verify(repository, never()).save(any());
    }

    @Test
    void shouldAllowCreationForWorkingBudget() {
        budget.setStatus(BudgetStatus.WORKING);
        stubFound(budget);
        stubCreateSuccess();

        BudgetResponseDTO response = service.createPaymentLink(budgetId);

        assertThat(response.getStatus()).isEqualTo(BudgetStatus.WORKING);
        assertThat(response.getPaymentStatus()).isEqualTo(PaymentStatus.PENDING);
        verify(paymentsClient).createPaymentLink(any());
    }

    @Test
    void shouldRejectIneligibleBudgetStatuses() {
        List<BudgetStatus> ineligible = List.of(
                BudgetStatus.DRAFT,
                BudgetStatus.SEND,
                BudgetStatus.WAITING,
                BudgetStatus.DENY,
                BudgetStatus.CANCEL,
                BudgetStatus.DONE,
                BudgetStatus.DELETED
        );
        stubFound(budget);
        for (BudgetStatus status : ineligible) {
            budget.setStatus(status);

            assertThatThrownBy(() -> service.createPaymentLink(budgetId))
                    .as("status %s", status)
                    .isInstanceOf(CustomExceptions.ConflictException.class);
        }
        verifyNoInteractions(paymentsClient);
        verify(repository, never()).save(any());
    }

    @Test
    void shouldReturnNotFoundWhenBudgetIsMissingOrFromAnotherUser() {
        when(repository.findByIdAndUserId(budgetId, userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.createPaymentLink(budgetId))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class);

        verifyNoInteractions(paymentsClient);
    }

    @Test
    void shouldRejectZeroOrNegativeTotal() {
        Budget zeroBudget = new Budget();
        zeroBudget.setId(budgetId);
        zeroBudget.setUserId(userId);
        zeroBudget.setStatus(BudgetStatus.APPROVED);
        zeroBudget.setClient(client);
        when(repository.findByIdAndUserId(budgetId, userId)).thenReturn(Optional.of(zeroBudget));

        assertThatThrownBy(() -> service.createPaymentLink(budgetId))
                .isInstanceOf(CustomExceptions.BadRequestException.class);

        Budget negativeBudget = new Budget();
        negativeBudget.setId(budgetId);
        negativeBudget.setUserId(userId);
        negativeBudget.setStatus(BudgetStatus.APPROVED);
        negativeBudget.setClient(client);
        addItem(negativeBudget, 1, -10.0);
        when(repository.findByIdAndUserId(budgetId, userId)).thenReturn(Optional.of(negativeBudget));

        assertThatThrownBy(() -> service.createPaymentLink(budgetId))
                .isInstanceOf(CustomExceptions.BadRequestException.class);

        verifyNoInteractions(paymentsClient);
        verify(repository, never()).save(any());
    }

    @Test
    void shouldConvertTotalToCentsWithHalfUpRounding() {
        Budget roundingBudget = new Budget();
        roundingBudget.setId(budgetId);
        roundingBudget.setUserId(userId);
        roundingBudget.setStatus(BudgetStatus.APPROVED);
        roundingBudget.setClient(client);
        addItem(roundingBudget, 1, 10.005);
        stubFound(roundingBudget);
        when(paymentsClient.createPaymentLink(any()))
                .thenReturn(new PaymentLinkResult(
                        "id", "plink_round", "https://pay.example.com/round", 1001L, "ACTIVE"));
        when(repository.save(any(Budget.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.createPaymentLink(budgetId);

        ArgumentCaptor<CreatePaymentLinkCommand> captor =
                ArgumentCaptor.forClass(CreatePaymentLinkCommand.class);
        verify(paymentsClient).createPaymentLink(captor.capture());
        assertThat(captor.getValue().amountCents()).isEqualTo(1001L);
    }

    @Test
    void shouldRejectAlreadyPaidBudget() {
        budget.setPaymentStatus(PaymentStatus.PAID);
        stubFound(budget);

        assertThatThrownBy(() -> service.createPaymentLink(budgetId))
                .isInstanceOf(CustomExceptions.ConflictException.class)
                .hasMessage("Orçamento já pago");

        verifyNoInteractions(paymentsClient);
        verify(repository, never()).save(any());
    }

    @Test
    void shouldReturnCurrentLinkWhenPendingWithUrlWithoutCallingPayments() {
        budget.setPaymentStatus(PaymentStatus.PENDING);
        budget.setPaymentUrl("https://checkout.stripe.com/c/pay/existing");
        budget.setPaymentLinkId("plink_existing");
        budget.setPaymentAmountCents(2550L);
        stubFound(budget);

        BudgetResponseDTO response = service.createPaymentLink(budgetId);

        assertThat(response.getPaymentUrl()).isEqualTo("https://checkout.stripe.com/c/pay/existing");
        assertThat(response.getPaymentStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(response.getPaymentLinkId()).isEqualTo("plink_existing");
        verifyNoInteractions(paymentsClient);
        verify(repository, never()).save(any());
    }

    @Test
    void shouldCreateLinkWhenPendingWithoutUrl() {
        budget.setPaymentStatus(PaymentStatus.PENDING);
        stubFound(budget);
        stubCreateSuccess();

        BudgetResponseDTO response = service.createPaymentLink(budgetId);

        assertThat(response.getPaymentStatus()).isEqualTo(PaymentStatus.PENDING);
        verify(paymentsClient).createPaymentLink(any());
    }

    @Test
    void shouldGenerateApprovalTokenWhenMissingAndNormalizeReturnUrl() {
        BudgetServiceImpl customService = new BudgetServiceImpl(
                repository, clientRepository, tenantFilter, paymentsClient, financeSyncService,
                "https://app.example.com///", "custom/approval/", 30);
        budget.setApprovalToken(null);
        stubFound(budget);
        stubCreateSuccess();

        customService.createPaymentLink(budgetId);

        assertThat(budget.getApprovalToken()).isNotNull();
        ArgumentCaptor<CreatePaymentLinkCommand> captor =
                ArgumentCaptor.forClass(CreatePaymentLinkCommand.class);
        verify(paymentsClient).createPaymentLink(captor.capture());
        assertThat(captor.getValue().approvalToken()).isEqualTo(budget.getApprovalToken());
        assertThat(captor.getValue().returnUrl())
                .isEqualTo("https://app.example.com/custom/approval/" + budget.getApprovalToken());
    }

    @Test
    void shouldHandleBudgetWithoutClient() {
        budget.setClient(null);
        stubFound(budget);
        stubCreateSuccess();

        BudgetResponseDTO response = service.createPaymentLink(budgetId);

        ArgumentCaptor<CreatePaymentLinkCommand> captor =
                ArgumentCaptor.forClass(CreatePaymentLinkCommand.class);
        verify(paymentsClient).createPaymentLink(captor.capture());
        assertThat(captor.getValue().clientName()).isNull();
        assertThat(captor.getValue().clientEmail()).isNull();
        assertThat(response.getPaymentStatus()).isEqualTo(PaymentStatus.PENDING);
    }

    @Test
    void shouldPropagatePaymentIntegrationFailureWithoutPersisting() {
        stubFound(budget);
        when(paymentsClient.createPaymentLink(any()))
                .thenThrow(new CustomExceptions.PaymentIntegrationException(
                        503, "Serviço de pagamentos indisponível"));

        assertThatThrownBy(() -> service.createPaymentLink(budgetId))
                .isInstanceOf(CustomExceptions.PaymentIntegrationException.class)
                .extracting(ex -> ((CustomExceptions.PaymentIntegrationException) ex).getStatus())
                .isEqualTo(503);

        assertThat(budget.getPaymentStatus()).isEqualTo(PaymentStatus.NONE);
        assertThat(budget.getPaymentUrl()).isNull();
        assertThat(budget.getPaymentLinkId()).isNull();
        verify(repository, never()).save(any());
    }

    @Test
    void shouldRejectMalformedPaymentsResponse() {
        stubFound(budget);
        when(paymentsClient.createPaymentLink(any()))
                .thenReturn(new PaymentLinkResult("id", " ", "https://pay.example.com", 2550L, "ACTIVE"));

        assertThatThrownBy(() -> service.createPaymentLink(budgetId))
                .isInstanceOf(CustomExceptions.PaymentIntegrationException.class)
                .extracting(ex -> ((CustomExceptions.PaymentIntegrationException) ex).getStatus())
                .isEqualTo(502);

        assertThat(budget.getPaymentStatus()).isEqualTo(PaymentStatus.NONE);
        verify(repository, never()).save(any());
    }

    @Test
    void shouldUpdatePaymentStatusToPaid() {
        budget.setPaymentStatus(PaymentStatus.PENDING);
        budget.setPaymentUrl("https://pay.example.com/1");
        budget.setPaymentLinkId("plink_1");
        budget.setPaymentAmountCents(2550L);
        when(repository.findById(budgetId)).thenReturn(Optional.of(budget));
        Instant paidAt = Instant.parse("2026-01-10T12:00:00Z");

        service.updatePaymentStatus(new InternalPaymentStatusRequestDTO(
                budgetId, "plink_1", "PAID", paidAt));

        assertThat(budget.getPaymentStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(budget.getPaidAt()).isEqualTo(paidAt);
        assertThat(budget.getStatus()).isEqualTo(BudgetStatus.APPROVED);
        assertThat(budget.getPaymentUrl()).isEqualTo("https://pay.example.com/1");
        assertThat(budget.getPaymentLinkId()).isEqualTo("plink_1");
        assertThat(budget.getPaymentAmountCents()).isEqualTo(2550L);
        verify(repository).save(budget);
        verify(financeSyncService).syncIfEligible(budget);
    }

    @Test
    void shouldSetPaidAtToNowWhenMissing() {
        budget.setPaymentStatus(PaymentStatus.PENDING);
        budget.setPaymentLinkId("plink_1");
        when(repository.findById(budgetId)).thenReturn(Optional.of(budget));

        service.updatePaymentStatus(new InternalPaymentStatusRequestDTO(
                budgetId, "plink_1", "PAID", null));

        assertThat(budget.getPaymentStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(budget.getPaidAt()).isNotNull();
        verify(repository).save(budget);
    }

    @Test
    void shouldUpdatePaymentStatusToCanceledOrExpired() {
        budget.setPaymentStatus(PaymentStatus.PENDING);
        budget.setPaymentLinkId("plink_1");
        when(repository.findById(budgetId)).thenReturn(Optional.of(budget));

        service.updatePaymentStatus(new InternalPaymentStatusRequestDTO(
                budgetId, "plink_1", "CANCELED", null));
        assertThat(budget.getPaymentStatus()).isEqualTo(PaymentStatus.CANCELED);
        assertThat(budget.getPaidAt()).isNull();

        service.updatePaymentStatus(new InternalPaymentStatusRequestDTO(
                budgetId, "plink_1", "EXPIRED", null));
        assertThat(budget.getPaymentStatus()).isEqualTo(PaymentStatus.EXPIRED);
        verify(repository, org.mockito.Mockito.times(2)).save(budget);
        verify(financeSyncService, never()).syncIfEligible(any());
    }

    @Test
    void shouldAcceptCallbackWhenNoLinkWasStored() {
        budget.setPaymentStatus(PaymentStatus.PENDING);
        budget.setPaymentLinkId(null);
        when(repository.findById(budgetId)).thenReturn(Optional.of(budget));

        service.updatePaymentStatus(new InternalPaymentStatusRequestDTO(
                budgetId, "plink_any", "PAID", null));

        assertThat(budget.getPaymentStatus()).isEqualTo(PaymentStatus.PAID);
        verify(repository).save(budget);
    }

    @Test
    void shouldIgnoreStalePaymentLinkCallback() {
        budget.setPaymentStatus(PaymentStatus.PENDING);
        budget.setPaymentLinkId("plink_current");
        when(repository.findById(budgetId)).thenReturn(Optional.of(budget));

        service.updatePaymentStatus(new InternalPaymentStatusRequestDTO(
                budgetId, "plink_old", "PAID", Instant.now()));
        service.updatePaymentStatus(new InternalPaymentStatusRequestDTO(
                budgetId, null, "PAID", Instant.now()));

        assertThat(budget.getPaymentStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(budget.getPaidAt()).isNull();
        verify(repository, never()).save(any());
    }

    @Test
    void shouldTreatPaidAsTerminalAndIdempotent() {
        budget.setPaymentStatus(PaymentStatus.PAID);
        budget.setPaymentLinkId("plink_1");
        Instant originalPaidAt = Instant.parse("2026-01-10T12:00:00Z");
        budget.setPaidAt(originalPaidAt);
        when(repository.findById(budgetId)).thenReturn(Optional.of(budget));

        service.updatePaymentStatus(new InternalPaymentStatusRequestDTO(
                budgetId, "plink_1", "CANCELED", null));
        service.updatePaymentStatus(new InternalPaymentStatusRequestDTO(
                budgetId, "plink_1", "EXPIRED", null));
        service.updatePaymentStatus(new InternalPaymentStatusRequestDTO(
                budgetId, "plink_1", "PENDING", null));
        service.updatePaymentStatus(new InternalPaymentStatusRequestDTO(
                budgetId, "plink_1", "PAID", Instant.parse("2026-02-01T00:00:00Z")));

        assertThat(budget.getPaymentStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(budget.getPaidAt()).isEqualTo(originalPaidAt);
        verify(repository, never()).save(any());
        verify(financeSyncService).syncIfEligible(budget);
    }

    @Test
    void shouldFillPaidAtForLegacyPaidBudgetWithoutTimestamp() {
        budget.setPaymentStatus(PaymentStatus.PAID);
        budget.setPaymentLinkId("plink_1");
        budget.setPaidAt(null);
        when(repository.findById(budgetId)).thenReturn(Optional.of(budget));
        Instant paidAt = Instant.parse("2026-02-01T00:00:00Z");

        service.updatePaymentStatus(new InternalPaymentStatusRequestDTO(
                budgetId, "plink_1", "PAID", paidAt));

        assertThat(budget.getPaidAt()).isEqualTo(paidAt);
        verify(repository).save(budget);
        verify(financeSyncService).syncIfEligible(budget);
    }

    @Test
    void shouldRejectInvalidPaymentStatusValues() {
        for (String invalid : List.of("NONE", "UNKNOWN", " ", "")) {
            assertThatThrownBy(() -> service.updatePaymentStatus(
                    new InternalPaymentStatusRequestDTO(budgetId, "plink_1", invalid, null)))
                    .as("status %s", invalid)
                    .isInstanceOf(CustomExceptions.BadRequestException.class);
        }
        assertThatThrownBy(() -> service.updatePaymentStatus(
                new InternalPaymentStatusRequestDTO(budgetId, "plink_1", null, null)))
                .isInstanceOf(CustomExceptions.BadRequestException.class);
        assertThatThrownBy(() -> service.updatePaymentStatus(
                new InternalPaymentStatusRequestDTO(null, "plink_1", "PAID", null)))
                .isInstanceOf(CustomExceptions.BadRequestException.class);
        verifyNoInteractions(repository);
    }

    @Test
    void shouldReturnNotFoundWhenCallbackReferencesMissingBudget() {
        when(repository.findById(budgetId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.updatePaymentStatus(
                new InternalPaymentStatusRequestDTO(budgetId, "plink_1", "PAID", null)))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class);

        verify(repository, never()).save(any());
    }

    @Test
    void shouldPreservePaymentFieldsOnBudgetUpdate() {
        budget.setPaymentStatus(PaymentStatus.PENDING);
        budget.setPaymentUrl("https://pay.example.com/1");
        budget.setPaymentLinkId("plink_1");
        budget.setPaymentAmountCents(2550L);
        Instant paidAt = Instant.parse("2026-01-10T12:00:00Z");
        budget.setPaidAt(paidAt);
        when(repository.findByIdAndUserId(budgetId, userId)).thenReturn(Optional.of(budget));
        when(repository.save(any(Budget.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UpdateBudgetRequestDTO request = new UpdateBudgetRequestDTO(
                "Novo título", "Nova descrição", 1, List.of(), "Termos", "Obs",
                BudgetStatus.APPROVED, null);

        BudgetResponseDTO response = service.update(budgetId, request);

        assertThat(response.getTitle()).isEqualTo("Novo título");
        assertThat(response.getPaymentStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(response.getPaymentUrl()).isEqualTo("https://pay.example.com/1");
        assertThat(response.getPaymentLinkId()).isEqualTo("plink_1");
        assertThat(response.getPaidAt()).isEqualTo(paidAt);
        assertThat(budget.getPaymentAmountCents()).isEqualTo(2550L);
    }
}
