package com.edu.silva.budgets.services;

import com.edu.silva.common.enums.Status;
import com.edu.silva.budgets.domain.dtos.ItemDTO;
import com.edu.silva.budgets.domain.dtos.requests.NewBudgetRequestDTO;
import com.edu.silva.budgets.domain.dtos.requests.UpdateBudgetRequestDTO;
import com.edu.silva.budgets.domain.dtos.responses.BudgetResponseDTO;
import com.edu.silva.budgets.domain.entities.Budget;
import com.edu.silva.budgets.domain.entities.Client;
import com.edu.silva.budgets.domain.entities.Item;
import com.edu.silva.budgets.domain.enums.BudgetStatus;
import com.edu.silva.budgets.infra.config.TenantFilter;
import com.edu.silva.budgets.infra.config.UserContext;
import com.edu.silva.budgets.infra.exceptions.CustomExceptions;
import com.edu.silva.budgets.repositories.BudgetRepository;
import com.edu.silva.budgets.repositories.ClientRepository;
import com.edu.silva.budgets.client.PaymentsClient;
import com.edu.silva.budgets.services.impl.BudgetServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BudgetServiceImplCoverageTest {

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
        clientId = UUID.randomUUID();
        UserContext.setUser(userId);
        lenient().when(tenantFilter.currentUserId()).thenReturn(userId);

        client = new Client();
        client.setId(clientId);
        client.setName("Cliente");
        client.setUserId(userId);

        budget = new Budget();
        budget.setId(budgetId);
        budget.setUserId(userId);
        budget.setClient(client);
        budget.setTitle("Orçamento");
        budget.setStatus(BudgetStatus.WAITING);
        budget.setItems(new ArrayList<>());
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    private Page<Budget> pageOf(Budget... budgets) {
        return new PageImpl<>(List.of(budgets), PageRequest.of(0, 10), budgets.length);
    }

    @Test
    void shouldSaveBudgetWithItemsAndApprovalToken() {
        UUID itemClientId = UUID.randomUUID();
        NewBudgetRequestDTO request = new NewBudgetRequestDTO(
                "Proposta",
                itemClientId,
                1,
                "Descrição",
                List.of(new ItemDTO(null, "Item 1", "Detalhe", 2, 10.0, 0)),
                "Termos",
                "Observações"
        );
        when(clientRepository.findByIdAndUserId(itemClientId, userId)).thenReturn(Optional.of(client));
        when(repository.save(any(Budget.class))).thenAnswer(invocation -> invocation.getArgument(0));

        BudgetResponseDTO result = service.save(request);

        verify(tenantFilter).apply();
        verify(clientRepository).findByIdAndUserId(itemClientId, userId);
        ArgumentCaptor<Budget> captor = ArgumentCaptor.forClass(Budget.class);
        verify(repository).save(captor.capture());
        Budget saved = captor.getValue();
        assertThat(saved.getStatus()).isEqualTo(BudgetStatus.DRAFT);
        assertThat(saved.getUserId()).isEqualTo(userId);
        assertThat(saved.getTitle()).isEqualTo("Proposta");
        assertThat(saved.getDescription()).isEqualTo("Descrição");
        assertThat(saved.getValidate()).isEqualTo(1);
        assertThat(saved.getTerms()).isEqualTo("Termos");
        assertThat(saved.getObservations()).isEqualTo("Observações");
        assertThat(saved.getClient()).isSameAs(client);
        assertThat(saved.getApprovalToken()).isNotNull();
        assertThat(saved.getItems()).hasSize(1);
        Item item = saved.getItems().getFirst();
        assertThat(item.getName()).isEqualTo("Item 1");
        assertThat(item.getDescription()).isEqualTo("Detalhe");
        assertThat(item.getQuantity()).isEqualTo(2);
        assertThat(item.getPriceUn()).isEqualTo(10.0);
        assertThat(item.getStatus()).isEqualTo(Status.ACTIVE);
        assertThat(item.getUserId()).isEqualTo(userId);
        assertThat(item.getBudget()).isSameAs(saved);

        assertThat(result.getId()).isEqualTo(saved.getId());
        assertThat(result.getTitle()).isEqualTo("Proposta");
        assertThat(result.getStatus()).isEqualTo(BudgetStatus.DRAFT);
        assertThat(result.getApprovalToken()).isEqualTo(saved.getApprovalToken());
        assertThat(result.getItems()).hasSize(1);
        assertThat(result.getTotal()).isEqualTo(20.0);
    }

    @Test
    void shouldThrowWhenSavingBudgetWithUnknownClient() {
        UUID unknownClient = UUID.randomUUID();
        NewBudgetRequestDTO request = new NewBudgetRequestDTO(
                "Proposta",
                unknownClient,
                1,
                "Descrição",
                List.of(new ItemDTO(null, "Item", null, 1, 5.0, 0)),
                null,
                null
        );
        when(clientRepository.findByIdAndUserId(unknownClient, userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.save(request))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("Client não encontrado: " + unknownClient);

        verify(repository, never()).save(any(Budget.class));
    }

    @Test
    void shouldDeleteBudgetOwnedByCurrentTenant() {
        when(repository.findByIdAndUserId(budgetId, userId)).thenReturn(Optional.of(budget));

        service.delete(budgetId);

        verify(tenantFilter).apply();
        verify(repository).findByIdAndUserId(budgetId, userId);
        verify(repository).deleteById(budgetId);
    }

    @Test
    void shouldNotDeleteBudgetFromAnotherTenant() {
        when(repository.findByIdAndUserId(budgetId, userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.delete(budgetId))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class);

        verify(repository, never()).deleteById(any(UUID.class));
    }

    @Test
    void shouldFindAllWithoutFilters() {
        when(repository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(pageOf(budget));

        Page<BudgetResponseDTO> result = service.findAll(0, 10, null, null, null);

        verify(tenantFilter).apply();
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findAll(any(Specification.class), captor.capture());
        assertThat(captor.getValue().getPageNumber()).isZero();
        assertThat(captor.getValue().getPageSize()).isEqualTo(10);
        assertThat(result.getContent()).extracting(BudgetResponseDTO::getTitle).containsExactly("Orçamento");
    }

    @Test
    void shouldFindAllByTitleOnly() {
        when(repository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(pageOf(budget));

        Page<BudgetResponseDTO> result = service.findAll(0, 10, "Orç", null, null);

        verify(repository).findAll(any(Specification.class), any(Pageable.class));
        assertThat(result.getContent()).hasSize(1);
    }

    @Test
    void shouldFindAllByStatusOnly() {
        when(repository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(pageOf(budget));

        Page<BudgetResponseDTO> result = service.findAll(0, 10, null, "waiting", null);

        verify(repository).findAll(any(Specification.class), any(Pageable.class));
        assertThat(result.getContent()).hasSize(1);
    }

    @Test
    void shouldFindAllByTitleAndStatus() {
        when(repository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(pageOf(budget));

        Page<BudgetResponseDTO> result = service.findAll(0, 10, "Orç", "approved", null);

        verify(repository).findAll(any(Specification.class), any(Pageable.class));
        assertThat(result.getContent()).hasSize(1);
    }

    @Test
    void shouldFindAllByPaymentStatusOnly() {
        when(repository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(pageOf(budget));

        Page<BudgetResponseDTO> result = service.findAll(0, 10, null, null, "pending");

        verify(repository).findAll(any(Specification.class), any(Pageable.class));
        assertThat(result.getContent()).hasSize(1);
    }

    @Test
    void shouldFindAllByTitleStatusAndPaymentStatus() {
        when(repository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(pageOf(budget));

        Page<BudgetResponseDTO> result = service.findAll(0, 10, "Orç", "working", "paid");

        verify(repository).findAll(any(Specification.class), any(Pageable.class));
        assertThat(result.getContent()).hasSize(1);
    }

    @Test
    void shouldRejectInvalidStatusOnFindAll() {
        assertThatThrownBy(() -> service.findAll(0, 10, null, "invalid", null))
                .isInstanceOf(CustomExceptions.InvalidStatusException.class)
                .hasMessage("Status inválido para BudgetStatus: invalid");

        verifyNoInteractions(repository);
    }

    @Test
    void shouldRejectInvalidPaymentStatusOnFindAll() {
        assertThatThrownBy(() -> service.findAll(0, 10, null, null, "invalid"))
                .isInstanceOf(CustomExceptions.InvalidStatusException.class)
                .hasMessage("Status inválido para PaymentStatus: invalid");

        verifyNoInteractions(repository);
    }

    @Test
    void shouldFindBudgetByIdForCurrentTenant() {
        when(repository.findByIdAndUserId(budgetId, userId)).thenReturn(Optional.of(budget));

        BudgetResponseDTO result = service.findById(budgetId);

        verify(tenantFilter).apply();
        assertThat(result.getId()).isEqualTo(budgetId);
        assertThat(result.getTitle()).isEqualTo("Orçamento");
    }

    @Test
    void shouldThrowWhenBudgetNotFoundById() {
        when(repository.findByIdAndUserId(budgetId, userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findById(budgetId))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("Budget não encontrado: " + budgetId);
    }

    @Test
    void shouldFindBudgetByApprovalToken() {
        UUID token = UUID.randomUUID();
        budget.setApprovalToken(token);
        when(repository.findByApprovalToken(token)).thenReturn(Optional.of(budget));

        BudgetResponseDTO result = service.findByApprovalToken(token);

        verify(repository).findByApprovalToken(token);
        assertThat(result.getApprovalToken()).isEqualTo(token);
    }

    @Test
    void shouldThrowWhenApprovalTokenNotFound() {
        UUID token = UUID.randomUUID();
        when(repository.findByApprovalToken(token)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findByApprovalToken(token))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("Budget não encontrado: " + token);
    }

    @Test
    void shouldUpdateBudgetItemsGenerateApprovalTokenAndRemoveMissingItems() {
        UUID existingItemId = UUID.randomUUID();
        UUID removedItemId = UUID.randomUUID();
        Item existingItem = new Item();
        existingItem.setId(existingItemId);
        existingItem.setName("Antigo");
        existingItem.setDescription("Antiga");
        existingItem.setQuantity(1);
        existingItem.setPriceUn(10.0);
        existingItem.setStatus(Status.INACTIVE);
        Item removedItem = new Item();
        removedItem.setId(removedItemId);
        removedItem.setName("Remover");
        budget.setApprovalToken(null);
        budget.setItems(new ArrayList<>(List.of(existingItem, removedItem)));
        budget.setKanbanOrder(null);

        UpdateBudgetRequestDTO request = new UpdateBudgetRequestDTO(
                "Atualizado",
                "Nova descrição",
                2,
                List.of(
                        new ItemDTO(existingItemId, "Atualizado", "Nova", 3, 20.0, 0),
                        new ItemDTO(null, "Novo item", "Detalhe", 1, 5.0, 0)
                ),
                "Novos termos",
                "Novas observações",
                BudgetStatus.WAITING,
                null
        );
        when(repository.findByIdAndUserId(budgetId, userId)).thenReturn(Optional.of(budget));
        when(repository.save(any(Budget.class))).thenAnswer(invocation -> invocation.getArgument(0));

        BudgetResponseDTO result = service.update(budgetId, request);

        verify(tenantFilter).apply();
        verify(repository).save(budget);
        assertThat(budget.getTitle()).isEqualTo("Atualizado");
        assertThat(budget.getDescription()).isEqualTo("Nova descrição");
        assertThat(budget.getValidate()).isEqualTo(2);
        assertThat(budget.getTerms()).isEqualTo("Novos termos");
        assertThat(budget.getObservations()).isEqualTo("Novas observações");
        assertThat(budget.getApprovalToken()).isNotNull();
        assertThat(budget.getItems()).hasSize(2)
                .extracting(Item::getName)
                .containsExactlyInAnyOrder("Atualizado", "Novo item");
        Item updated = budget.getItems().stream()
                .filter(item -> existingItemId.equals(item.getId()))
                .findFirst()
                .orElseThrow();
        assertThat(updated.getName()).isEqualTo("Atualizado");
        assertThat(updated.getDescription()).isEqualTo("Nova");
        assertThat(updated.getQuantity()).isEqualTo(3);
        assertThat(updated.getPriceUn()).isEqualTo(20.0);
        assertThat(updated.getStatus()).isEqualTo(Status.ACTIVE);
        Item created = budget.getItems().stream()
                .filter(item -> item.getId() == null)
                .findFirst()
                .orElseThrow();
        assertThat(created.getStatus()).isEqualTo(Status.ACTIVE);
        assertThat(created.getUserId()).isEqualTo(userId);
        assertThat(created.getBudget()).isSameAs(budget);
        assertThat(result.getApprovalToken()).isEqualTo(budget.getApprovalToken());
        assertThat(result.getTotal()).isEqualTo(65.0);
    }

    @Test
    void shouldShiftKanbanOrderWhenOrderChanges() {
        budget.setStatus(BudgetStatus.APPROVED);
        budget.setKanbanOrder(1);
        UpdateBudgetRequestDTO request = new UpdateBudgetRequestDTO(
                "Orçamento",
                null,
                0,
                List.of(),
                null,
                null,
                null,
                3
        );
        when(repository.findByIdAndUserId(budgetId, userId)).thenReturn(Optional.of(budget));
        when(repository.save(any(Budget.class))).thenAnswer(invocation -> invocation.getArgument(0));

        BudgetResponseDTO result = service.update(budgetId, request);

        verify(repository).shiftOrders(BudgetStatus.APPROVED, 3, budgetId, userId);
        assertThat(budget.getKanbanOrder()).isEqualTo(3);
        assertThat(result.getStatus()).isEqualTo(BudgetStatus.APPROVED);
    }

    @Test
    void shouldNotShiftKanbanOrderWhenOrderIsUnchanged() {
        budget.setStatus(BudgetStatus.APPROVED);
        budget.setKanbanOrder(2);
        UpdateBudgetRequestDTO request = new UpdateBudgetRequestDTO(
                "Orçamento",
                null,
                0,
                List.of(),
                null,
                null,
                null,
                2
        );
        when(repository.findByIdAndUserId(budgetId, userId)).thenReturn(Optional.of(budget));
        when(repository.save(any(Budget.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.update(budgetId, request);

        verify(repository, never()).shiftOrders(any(), any(), any(), any());
        assertThat(budget.getKanbanOrder()).isEqualTo(2);
    }

    @Test
    void shouldThrowWhenUpdatingMissingBudget() {
        UpdateBudgetRequestDTO request = new UpdateBudgetRequestDTO(
                "Orçamento", null, 0, List.of(), null, null, null, null);
        when(repository.findByIdAndUserId(budgetId, userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.update(budgetId, request))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("Budget não encontrado: " + budgetId);

        verify(repository, never()).save(any(Budget.class));
    }

    @Test
    void shouldDenyThroughApprovalToken() {
        UUID token = UUID.randomUUID();
        budget.setApprovalToken(token);
        when(repository.findByApprovalToken(token)).thenReturn(Optional.of(budget));
        when(repository.save(any(Budget.class))).thenAnswer(invocation -> invocation.getArgument(0));

        BudgetResponseDTO result = service.decideByApprovalToken(token, BudgetStatus.DENY);

        assertThat(result.getStatus()).isEqualTo(BudgetStatus.DENY);
        verify(repository).save(budget);
    }

    @Test
    void shouldThrowWhenDecidingWithUnknownToken() {
        UUID token = UUID.randomUUID();
        when(repository.findByApprovalToken(token)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.decideByApprovalToken(token, BudgetStatus.APPROVED))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("Budget não encontrado: " + token);

        verify(repository, never()).save(any(Budget.class));
    }
}
