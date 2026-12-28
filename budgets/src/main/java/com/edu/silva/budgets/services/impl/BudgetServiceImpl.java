package com.edu.silva.budgets.services.impl;

import com.edu.silva.common.enums.Status;
import com.edu.silva.budgets.client.CreatePaymentLinkCommand;
import com.edu.silva.budgets.client.PaymentLinkResult;
import com.edu.silva.budgets.client.PaymentsClient;
import com.edu.silva.budgets.domain.dtos.ItemDTO;
import com.edu.silva.budgets.domain.dtos.requests.InternalPaymentStatusRequestDTO;
import com.edu.silva.budgets.domain.dtos.requests.NewBudgetRequestDTO;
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
import com.edu.silva.budgets.services.BudgetFinanceSyncService;
import com.edu.silva.budgets.services.BudgetService;
import jakarta.persistence.criteria.Predicate;
import lombok.NonNull;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class BudgetServiceImpl implements BudgetService {

    private static final String CURRENCY_BRL = "BRL";
    private static final String DEFAULT_PUBLIC_URL = "http://localhost";
    private static final String DEFAULT_APPROVAL_PATH = "/app/budgets/approval/";
    private static final long DEFAULT_PUBLIC_LINK_TTL_DAYS = 30;

    private final BudgetRepository repository;
    private final ClientRepository clientRepository;
    private final TenantFilter tenantFilter;
    private final PaymentsClient paymentsClient;
    private final BudgetFinanceSyncService financeSyncService;
    private final String publicUrl;
    private final String approvalPath;
    private final long publicLinkTtlDays;

    public BudgetServiceImpl(
            BudgetRepository repository,
            ClientRepository clientRepository,
            TenantFilter tenantFilter,
            PaymentsClient paymentsClient,
            BudgetFinanceSyncService financeSyncService,
            @Value("${budgets.public-url:http://localhost}") String publicUrl,
            @Value("${budgets.approval-path:/app/budgets/approval/}") String approvalPath,
            @Value("${budgets.public-link-ttl-days:30}") long publicLinkTtlDays
    ) {
        this.repository = repository;
        this.clientRepository = clientRepository;
        this.tenantFilter = tenantFilter;
        this.paymentsClient = paymentsClient;
        this.financeSyncService = financeSyncService;
        this.publicUrl = publicUrl;
        this.approvalPath = approvalPath;
        this.publicLinkTtlDays = publicLinkTtlDays > 0
                ? publicLinkTtlDays : DEFAULT_PUBLIC_LINK_TTL_DAYS;
    }

    @Override
    @Transactional
    public BudgetResponseDTO save(NewBudgetRequestDTO dto) {
        tenantFilter.apply();
        UUID userId = UserContext.getUser();

        Client client = clientRepository.findByIdAndUserId(dto.client(), userId)
                .orElseThrow(() -> new CustomExceptions.EntityNotFoundException(Client.class.getSimpleName(), dto.client()));

        Budget budget = new Budget();
        budget.setStatus(BudgetStatus.DRAFT);
        budget.setUserId(userId);
        budget.setValidate(dto.validate());
        rotateApprovalToken(budget);
        budget.setTitle(dto.title());
        budget.setDescription(dto.description());
        budget.setObservations(dto.observations());
        budget.setTerms(dto.terms());
        budget.setClient(client);

        dto.items().forEach(i -> budget.getItems().add(createItem(i, budget, userId)));
        repository.save(budget);

        return new BudgetResponseDTO(budget);
    }

    @Override
    @Transactional
    public void delete(UUID id) {
        tenantFilter.apply();
        repository.findByIdAndUserId(id, tenantFilter.currentUserId())
                .orElseThrow(() -> new CustomExceptions.EntityNotFoundException(Budget.class.getSimpleName(), id));
        repository.deleteById(id);
    }

    @Override
    public Page<@NonNull BudgetResponseDTO> findAll(int page, int size, String title, String status, String paymentStatus) {
        tenantFilter.apply();
        Pageable pageable = PageRequest.of(page, size);

        return repository.findAll(
                specification(title, parseStatus(status), parsePaymentStatusFilter(paymentStatus)),
                pageable
        ).map(BudgetResponseDTO::new);
    }

    @Override
    public BudgetResponseDTO findById(UUID id) {
        tenantFilter.apply();
        return new BudgetResponseDTO(repository.findByIdAndUserId(id, tenantFilter.currentUserId())
                .orElseThrow(() -> new CustomExceptions.EntityNotFoundException(Budget.class.getSimpleName(), id)));
    }

    @Override
    @Transactional
    public BudgetResponseDTO update(UUID id, UpdateBudgetRequestDTO dto) {
        tenantFilter.apply();
        UUID userId = UserContext.getUser();

        return new BudgetResponseDTO(repository.findByIdAndUserId(id, userId)
                .map(budget -> {
                    if (dto.status() != null) {
                        if (dto.status() == BudgetStatus.DELETED) {
                            throw new CustomExceptions.InvalidStatusException(
                                    BudgetStatus.class.getSimpleName(), dto.status().name());
                        }
                        if (!budget.getStatus().canTransitionTo(dto.status())) {
                            throw new CustomExceptions.InvalidStatusException(
                                    "Transição de status inválida: "
                                            + budget.getStatus() + " -> " + dto.status());
                        }
                        budget.setStatus(dto.status());
                    }

                    boolean validateChanged = dto.validate() != budget.getValidate();
                    budget.setValidate(dto.validate());

                    // Orçamentos antigos podem não ter token/expiração; garante o link
                    // público a partir da primeira edição/envio.
                    if (budget.getApprovalToken() == null) {
                        rotateApprovalToken(budget);
                    } else if (budget.getApprovalTokenExpiresAt() == null || validateChanged) {
                        budget.setApprovalTokenExpiresAt(
                                calculateApprovalExpiry(dto.validate(), Instant.now()));
                    }

                    budget.setTitle(dto.title());
                    budget.setDescription(dto.description());
                    budget.setTerms(dto.terms());
                    budget.setObservations(dto.observations());

                    if (dto.kanbanOrder() != null && !dto.kanbanOrder().equals(budget.getKanbanOrder())) {
                        repository.shiftOrders(
                                budget.getStatus(),
                                dto.kanbanOrder(),
                                budget.getId(),
                                userId
                        );

                        budget.setKanbanOrder(dto.kanbanOrder());
                    }

                    Map<UUID, Item> existing = budget.getItems().stream()
                            .collect(Collectors.toMap(Item::getId, i -> i));

                    List<UUID> dtoItemIds = dto.items().stream()
                            .map(ItemDTO::getId)
                            .filter(Objects::nonNull)
                            .toList();

                    budget.getItems().removeIf(item ->
                            item.getId() != null && !dtoItemIds.contains(item.getId())
                    );

                    for (ItemDTO i : dto.items()) {
                        if (i.getId() != null && existing.containsKey(i.getId())) {
                            Item item = existing.get(i.getId());
                            item.setName(i.getName());
                            item.setDescription(i.getDescription());
                            item.setQuantity(i.getQuantity());
                            item.setPriceUn(i.getPrice());
                            item.setStatus(Status.ACTIVE);
                        } else {
                            budget.getItems().add(createItem(i, budget, userId));
                        }
                    }

                    return repository.save(budget);
                })
                .orElseThrow(() -> new CustomExceptions.EntityNotFoundException(Budget.class.getSimpleName(), id)));
    }

    @Override
    public BudgetResponseDTO findByApprovalToken(UUID token) {
        Budget budget = repository.findByApprovalToken(token)
                .orElseThrow(() -> new CustomExceptions.EntityNotFoundException(Budget.class.getSimpleName(), token));
        requireActivePublicLink(budget);
        return new BudgetResponseDTO(budget);
    }

    @Override
    @Transactional
    public BudgetResponseDTO decideByApprovalToken(UUID token, BudgetStatus decision) {
        if (decision != BudgetStatus.APPROVED && decision != BudgetStatus.DENY) {
            throw new CustomExceptions.InvalidStatusException(
                    "Decisão pública inválida: " + decision);
        }

        Budget budget = repository.findByApprovalToken(token)
                .orElseThrow(() -> new CustomExceptions.EntityNotFoundException(Budget.class.getSimpleName(), token));
        requireActivePublicLink(budget);

        if (budget.getStatus() != BudgetStatus.WAITING && budget.getStatus() != BudgetStatus.SEND) {
            throw new CustomExceptions.InvalidStatusException(
                    "Transição de status inválida: "
                            + budget.getStatus() + " -> " + decision);
        }

        if (!budget.getStatus().canTransitionTo(decision)) {
            throw new CustomExceptions.InvalidStatusException(
                    "Transição de status inválida: "
                            + budget.getStatus() + " -> " + decision);
        }

        budget.setStatus(decision);
        return new BudgetResponseDTO(repository.save(budget));
    }

    @Override
    @Transactional
    public BudgetResponseDTO regenerateApprovalToken(UUID id) {
        tenantFilter.apply();
        UUID userId = UserContext.getUser();

        Budget budget = repository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new CustomExceptions.EntityNotFoundException(
                        Budget.class.getSimpleName(), id));

        rotateApprovalToken(budget);
        return new BudgetResponseDTO(repository.save(budget));
    }

    @Override
    @Transactional
    public BudgetResponseDTO createPaymentLink(UUID id) {
        tenantFilter.apply();
        UUID userId = UserContext.getUser();

        Budget budget = repository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new CustomExceptions.EntityNotFoundException(
                        Budget.class.getSimpleName(), id));

        if (budget.getStatus() != BudgetStatus.APPROVED && budget.getStatus() != BudgetStatus.WORKING) {
            throw new CustomExceptions.ConflictException(
                    "Link de pagamento disponível apenas para orçamentos aprovados ou em execução");
        }
        if (budget.getPaymentStatus() == PaymentStatus.PAID) {
            throw new CustomExceptions.ConflictException("Orçamento já pago");
        }
        if (budget.getPaymentStatus() == PaymentStatus.PENDING && hasText(budget.getPaymentUrl())) {
            return new BudgetResponseDTO(budget);
        }

        long amountCents = calculateAmountCents(budget);

        ensureApprovalToken(budget);
        String returnUrl = buildReturnUrl(budget.getApprovalToken());
        Client client = budget.getClient();
        String clientName = client == null ? null : client.getName();
        String clientEmail = client == null ? null : client.getEmail();

        PaymentLinkResult result = paymentsClient.createPaymentLink(new CreatePaymentLinkCommand(
                budget.getId(),
                userId,
                budget.getApprovalToken(),
                clientName,
                clientEmail,
                amountCents,
                CURRENCY_BRL,
                budget.getTitle(),
                returnUrl
        ));

        if (result == null || !hasText(result.stripePaymentLinkId()) || !hasText(result.url())) {
            throw new CustomExceptions.PaymentIntegrationException(
                    502, "Falha ao gerar link de pagamento");
        }

        long totalCents = result.amountCents() != null ? result.amountCents() : amountCents;
        long baseCents = result.baseAmountCents() != null ? result.baseAmountCents() : amountCents;
        long feeCents = result.feeAmountCents() != null
                ? result.feeAmountCents() : Math.max(0, totalCents - baseCents);
        if (totalCents <= 0 || baseCents <= 0 || feeCents < 0
                || totalCents != baseCents + feeCents) {
            throw new CustomExceptions.PaymentIntegrationException(
                    502, "Resposta inválida do serviço de pagamentos");
        }

        budget.setPaymentUrl(result.url());
        budget.setPaymentStatus(PaymentStatus.PENDING);
        budget.setPaymentLinkId(result.stripePaymentLinkId());
        budget.setPaymentAmountCents(totalCents);
        budget.setPaymentBaseAmountCents(baseCents);
        budget.setPaymentFeeAmountCents(feeCents);
        repository.save(budget);

        return new BudgetResponseDTO(budget);
    }

    @Override
    @Transactional
    public void updatePaymentStatus(InternalPaymentStatusRequestDTO request) {
        if (request == null || request.budgetId() == null) {
            throw new CustomExceptions.BadRequestException("budgetId é obrigatório");
        }
        PaymentStatus newStatus = parsePaymentStatus(request.paymentStatus());

        Budget budget = repository.findById(request.budgetId())
                .orElseThrow(() -> new CustomExceptions.EntityNotFoundException(
                        Budget.class.getSimpleName(), request.budgetId()));

        if (hasText(budget.getPaymentLinkId())
                && !budget.getPaymentLinkId().equals(request.paymentLinkId())) {
            return;
        }

        if (budget.getPaymentStatus() == PaymentStatus.PAID) {
            if (newStatus == PaymentStatus.PAID) {
                if (budget.getPaidAt() == null) {
                    budget.setPaidAt(request.paidAt() != null ? request.paidAt() : Instant.now());
                    repository.save(budget);
                }
                financeSyncService.syncIfEligible(budget);
            }
            return;
        }

        budget.setPaymentStatus(newStatus);
        if (newStatus == PaymentStatus.PAID) {
            budget.setPaidAt(request.paidAt() != null ? request.paidAt() : Instant.now());
        }
        repository.save(budget);
        if (newStatus == PaymentStatus.PAID) {
            financeSyncService.syncIfEligible(budget);
        }
    }

    @Override
    @Transactional
    public BudgetResponseDTO retryFinanceSync(UUID id) {
        return financeSyncService.retrySync(id);
    }

    private void rotateApprovalToken(Budget budget) {
        budget.setApprovalToken(UUID.randomUUID());
        budget.setApprovalTokenExpiresAt(
                calculateApprovalExpiry(budget.getValidate(), Instant.now()));
    }

    private void ensureApprovalToken(Budget budget) {
        if (budget.getApprovalToken() == null) {
            rotateApprovalToken(budget);
        } else if (budget.getApprovalTokenExpiresAt() == null) {
            budget.setApprovalTokenExpiresAt(
                    calculateApprovalExpiry(budget.getValidate(), Instant.now()));
        }
    }

    private Instant calculateApprovalExpiry(int validate, Instant reference) {
        long days = validate > 0 ? validate : publicLinkTtlDays;
        return reference.plus(days, ChronoUnit.DAYS);
    }

    private void requireActivePublicLink(Budget budget) {
        Instant expiresAt = budget.getApprovalTokenExpiresAt();
        if (expiresAt != null && !expiresAt.isAfter(Instant.now())) {
            throw new CustomExceptions.GoneException("Link público expirado");
        }
    }

    private long calculateAmountCents(Budget budget) {
        double total = new BudgetResponseDTO(budget).getTotal();
        if (!Double.isFinite(total)) {
            throw new CustomExceptions.BadRequestException("Total do orçamento inválido");
        }
        long amountCents;
        try {
            amountCents = BigDecimal.valueOf(total)
                    .setScale(2, RoundingMode.HALF_UP)
                    .movePointRight(2)
                    .longValueExact();
        } catch (ArithmeticException e) {
            throw new CustomExceptions.BadRequestException("Total do orçamento inválido");
        }
        if (amountCents <= 0) {
            throw new CustomExceptions.BadRequestException(
                    "Orçamento com total zero ou negativo não pode gerar link de pagamento");
        }
        return amountCents;
    }

    private String buildReturnUrl(UUID approvalToken) {
        String base = hasText(publicUrl) ? publicUrl.trim() : DEFAULT_PUBLIC_URL;
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        String path = hasText(approvalPath) ? approvalPath.trim() : DEFAULT_APPROVAL_PATH;
        if (!path.startsWith("/")) {
            path = "/" + path;
        }
        if (!path.endsWith("/")) {
            path = path + "/";
        }
        return base + path + approvalToken;
    }

    private PaymentStatus parsePaymentStatus(String value) {
        if (value == null || value.isBlank()) {
            throw new CustomExceptions.BadRequestException("paymentStatus é obrigatório");
        }
        PaymentStatus status;
        try {
            status = PaymentStatus.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new CustomExceptions.BadRequestException("Status de pagamento inválido");
        }
        if (status == PaymentStatus.NONE) {
            throw new CustomExceptions.BadRequestException("Status de pagamento inválido");
        }
        return status;
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private Item createItem(ItemDTO i, Budget budget, UUID userId) {
        Item item = new Item();
        item.setBudget(budget);
        item.setUserId(userId);
        item.setName(i.getName());
        item.setDescription(i.getDescription());
        item.setQuantity(i.getQuantity());
        item.setPriceUn(i.getPrice());
        item.setStatus(Status.ACTIVE);
        return item;
    }

    private Specification<Budget> specification(String title, BudgetStatus status, PaymentStatus paymentStatus) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (title != null && !title.isBlank()) {
                String like = "%" + title.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.like(cb.lower(root.get("title")), like));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (paymentStatus != null) {
                predicates.add(cb.equal(root.get("paymentStatus"), paymentStatus));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private BudgetStatus parseStatus(String status) {
        if (status == null) {
            return null;
        }
        try {
            return BudgetStatus.valueOf(status.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new CustomExceptions.InvalidStatusException(BudgetStatus.class.getSimpleName(), status);
        }
    }

    private PaymentStatus parsePaymentStatusFilter(String paymentStatus) {
        if (paymentStatus == null || paymentStatus.isBlank()) {
            return null;
        }
        try {
            return PaymentStatus.valueOf(paymentStatus.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new CustomExceptions.InvalidStatusException(PaymentStatus.class.getSimpleName(), paymentStatus);
        }
    }
}
