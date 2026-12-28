package com.silva.edu.finances.services.impl;

import com.silva.edu.finances.domain.dtos.request.AddRecurrenceRequestDTO;
import com.silva.edu.finances.domain.dtos.request.UpdateRecurrenceRequestDTO;
import com.silva.edu.finances.domain.dtos.response.RecurrenceResponseDTO;
import com.silva.edu.finances.domain.entities.Category;
import com.silva.edu.finances.domain.entities.CreditCard;
import com.silva.edu.finances.domain.entities.Recurrence;
import com.silva.edu.finances.domain.entities.Transaction;
import com.silva.edu.finances.domain.enums.RecurrenceStatus;
import com.silva.edu.finances.domain.enums.RecurrenceType;
import com.silva.edu.finances.domain.enums.TransactionEntryType;
import com.silva.edu.finances.domain.enums.TransactionStatus;
import com.silva.edu.finances.infra.exceptions.CustomExceptions;
import com.silva.edu.finances.repositories.CreditCardRepository;
import com.silva.edu.finances.repositories.RecurrenceRepository;
import com.silva.edu.finances.repositories.TransactionRepository;
import com.silva.edu.finances.services.CategoryService;
import com.silva.edu.finances.services.RecurrenceService;
import com.silva.edu.finances.services.FinanceAccountService;
import lombok.NonNull;
import org.springframework.beans.BeanUtils;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
@Transactional
public class RecurrenceServiceImpl implements RecurrenceService {

    private final RecurrenceRepository repository;
    private final CategoryService categoryService;
    private final TransactionRepository transactionRepository;
    private final FinanceAccountService accountService;
    private final RecurrenceMaterializer materializer;
    private final CreditCardRepository creditCardRepository;

    public RecurrenceServiceImpl(RecurrenceRepository repository, CategoryService categoryService,
                                 TransactionRepository transactionRepository, FinanceAccountService accountService,
                                 RecurrenceMaterializer materializer, CreditCardRepository creditCardRepository) {
        this.repository = repository;
        this.categoryService = categoryService;
        this.transactionRepository = transactionRepository;
        this.accountService = accountService;
        this.materializer = materializer;
        this.creditCardRepository = creditCardRepository;
    }

    @Override
    public RecurrenceResponseDTO save(AddRecurrenceRequestDTO request) {
        Recurrence r = new Recurrence();
        BeanUtils.copyProperties(request, r);
        String accountId = request.accountId() == null || request.accountId().isBlank()
                ? accountService.getOrCreatePersonalDefault() : request.accountId().trim();
        accountService.requireAccess(accountId);
        r.setAccountId(accountId);
        r.setStatus(request.status() == null ? RecurrenceStatus.ACTIVE : request.status());
        if (r.getStatus() == RecurrenceStatus.DELETED)
            throw new IllegalArgumentException("Recurrences cannot be created as DELETED");
        validateInstallments(request.type(), request.installments(), request.payed());

        Category category = findCategory(request.categoryID());
        requireCategoryDirection(category, request.income());
        r.setCategory(category);
        r.setCreditCard(resolveCard(request.creditCardId(), accountId, request.income()));
        r.setUserId(accountService.ownerOf(accountId));
        repository.save(r);
        return new RecurrenceResponseDTO(r);
    }

    @Override
    public void delete(UUID id) {
        Recurrence recurrence = findEntity(id);
        transactionRepository.deletePendingByRecurrence(id, recurrence.getUserId());
        repository.delete(recurrence);
    }

    @Override
    public Page<@NonNull RecurrenceResponseDTO> findAll(int page, int size, String accountId) {
        if (accountId != null && !accountId.isBlank()) {
            accountService.requireAccess(accountId);
            materializer.materialize(accountId);
        } else {
            accountService.listMine().forEach(account -> materializer.materialize(account.id()));
        }
        Pageable pageable = PageRequest.of(page, size);
        var result = accountId == null || accountId.isBlank()
                ? repository.findAllByAccountIdIn(accountService.accessibleAccountIds(), pageable)
                : repository.findAllByAccountId(accountId, pageable);
        return result.map(RecurrenceResponseDTO::new);
    }

    @Override
    public RecurrenceResponseDTO findById(UUID id) {
        return new RecurrenceResponseDTO(findEntity(id));
    }

    @Override
    public RecurrenceResponseDTO update(UUID id, UpdateRecurrenceRequestDTO request) {
        Recurrence recurrence = findEntity(id);
        validateInstallments(recurrence.getType(), request.installments(), request.payed());
        recurrence.setDay(request.day());
        recurrence.setInstallments(request.installments());
        recurrence.setPayed(request.payed());
        recurrence.setTitle(request.title());
        recurrence.setValue(request.value());
        if (request.categoryID() != null) {
            Category category = findCategory(request.categoryID());
            requireCategoryDirection(category, request.income() == null ? category.isIncome() : request.income());
            recurrence.setCategory(category);
            recurrence.setIncome(category.isIncome());
        } else if (request.income() != null && recurrence.getCategory() == null) {
            recurrence.setIncome(request.income());
        }
        boolean cardChanged = false;
        if (request.creditCardId() != null) {
            // Vínculo novo com cartão só em despesa; a direção pode ser ajustada no mesmo request.
            if (recurrence.getCreditCard() == null && request.income() == null && recurrence.isIncome())
                throw new IllegalArgumentException("Card recurrences must be expenses");
            CreditCard card = resolveCard(request.creditCardId(), recurrence.getAccountId(), false);
            cardChanged = !Objects.equals(cardId(recurrence.getCreditCard()), card.getId());
            recurrence.setCreditCard(card);
        } else if (Boolean.TRUE.equals(request.clearCreditCard()) && recurrence.getCreditCard() != null) {
            recurrence.setCreditCard(null);
            cardChanged = true;
        }
        if (recurrence.getCreditCard() != null && recurrence.isIncome())
            throw new IllegalArgumentException("Card recurrences must be expenses");
        if (request.status() != null) {
            if (request.status() == RecurrenceStatus.DELETED)
                throw new IllegalArgumentException("Use the delete endpoint to remove a recurrence");
            recurrence.setStatus(request.status());
        }
        Recurrence saved = repository.save(recurrence);
        boolean categoryChanged = request.categoryID() != null;
        boolean cardUpdate = request.creditCardId() != null || Boolean.TRUE.equals(request.clearCreditCard()) || cardChanged;
        // Ocorrências confirmadas são histórico; só as pendentes seguem a nova categoria/cartão.
        if (categoryChanged || cardUpdate) {
            List<Transaction> pending = transactionRepository.findAllByRecurrenceIdAndUserIdAndStatus(
                    id, saved.getUserId(), TransactionStatus.PENDING);
            for (Transaction occurrence : pending) {
                if (categoryChanged) {
                    occurrence.setCategory(saved.getCategory());
                    occurrence.setIncome(saved.isIncome());
                }
                if (cardUpdate) {
                    occurrence.setCreditCard(saved.getCreditCard());
                    occurrence.setEntryType(saved.getCreditCard() == null
                            ? TransactionEntryType.NORMAL : TransactionEntryType.CARD);
                }
            }
            if (!pending.isEmpty()) transactionRepository.saveAll(pending);
        }
        return new RecurrenceResponseDTO(saved);
    }

    @Override
    public RecurrenceResponseDTO confirm(UUID id, BigDecimal value) {
        Recurrence recurrence = findEntity(id);
        if (recurrence.getStatus() != RecurrenceStatus.PENDING)
            throw new IllegalArgumentException("Only pending recurrences can be confirmed");
        BigDecimal amount = value == null ? recurrence.getValue() : value;
        if (amount == null || amount.signum() <= 0)
            throw new IllegalArgumentException("Recurrence value must be greater than zero");

        recordOccurrence(recurrence, amount);
        if (recurrence.getStatus() != RecurrenceStatus.PAYED)
            recurrence.setStatus(RecurrenceStatus.ACTIVE);
        return new RecurrenceResponseDTO(repository.save(recurrence));
    }

    /**
     * Records the occurrence being confirmed without changing the recurrence template, so a value
     * informed at confirmation time applies only to this launch.
     */
    private void recordOccurrence(Recurrence recurrence, BigDecimal amount) {
        LocalDate due = currentOccurrenceDate(recurrence.getDay());
        YearMonth month = YearMonth.from(due);
        Date start = toDate(month.atDay(1));
        Date end = toDate(month.plusMonths(1).atDay(1));
        List<Transaction> occurrences = transactionRepository.findRecurrenceOccurrences(
                recurrence.getId(), recurrence.getUserId(), start, end);
        Transaction occurrence = occurrences.stream()
                .filter(transaction -> transaction.getStatus() == TransactionStatus.PENDING)
                .findFirst()
                .orElse(null);

        // Already confirmed for this month: do not duplicate the launch.
        if (occurrence == null && !occurrences.isEmpty()) return;

        if (occurrence == null) {
            occurrence = new Transaction();
            occurrence.setUserId(recurrence.getUserId());
            occurrence.setAccountId(recurrence.getAccountId());
            occurrence.setTitle(recurrence.getTitle());
            occurrence.setIncome(recurrence.isIncome());
            occurrence.setCategory(recurrence.getCategory());
            occurrence.setRecurrence(recurrence);
            occurrence.setExecutionDate(toDate(due));
            occurrence.setCreditCard(recurrence.getCreditCard());
            occurrence.setEntryType(recurrence.getCreditCard() == null
                    ? TransactionEntryType.NORMAL : TransactionEntryType.CARD);
        }
        occurrence.setValue(amount);
        occurrence.setStatus(TransactionStatus.OK);
        transactionRepository.save(occurrence);

        if (recurrence.getType() == RecurrenceType.INSTALLMENT) {
            int payed = (recurrence.getPayed() == null ? 0 : recurrence.getPayed()) + 1;
            recurrence.setPayed(payed);
            if (recurrence.getInstallments() != null && payed >= recurrence.getInstallments()) {
                recurrence.setStatus(RecurrenceStatus.PAYED);
            }
        }
    }

    private static LocalDate currentOccurrenceDate(int day) {
        YearMonth month = YearMonth.from(LocalDate.now(ZoneOffset.UTC));
        return month.atDay(Math.min(day, month.lengthOfMonth()));
    }

    private static Date toDate(LocalDate date) {
        return Date.from(date.atStartOfDay(ZoneOffset.UTC).toInstant());
    }

    private Recurrence findEntity(UUID id) {
        Recurrence recurrence = repository.findById(id)
                .orElseThrow(() -> new CustomExceptions.EntityNotFoundException(Recurrence.class.getSimpleName(), id));
        if (recurrence.getAccountId() == null) {
            if (!accountService.visibleUserIds().contains(recurrence.getUserId()))
                throw new CustomExceptions.EntityNotFoundException(Recurrence.class.getSimpleName(), id);
        } else {
            accountService.requireAccess(recurrence.getAccountId());
        }
        return recurrence;
    }

    private Category findCategory(UUID categoryId) {
        return categoryService.requireAccessible(categoryId);
    }

    /** Cartão precisa ser da mesma conta e, no v1, só faz sentido em despesa. */
    private CreditCard resolveCard(UUID creditCardId, String accountId, boolean income) {
        if (creditCardId == null) return null;
        if (income) throw new IllegalArgumentException("Card recurrences must be expenses");
        CreditCard card = creditCardRepository.findById(creditCardId)
                .filter(found -> found.getStatus() != com.silva.edu.finances.domain.enums.CardStatus.DELETED)
                .orElseThrow(() -> new CustomExceptions.EntityNotFoundException(CreditCard.class.getSimpleName(), creditCardId));
        if (accountId == null || !accountId.equals(card.getAccountId()))
            throw new IllegalArgumentException("Credit card does not belong to the informed account");
        accountService.requireAccess(card.getAccountId());
        return card;
    }

    private static UUID cardId(CreditCard card) {
        return card == null ? null : card.getId();
    }

    private void requireCategoryDirection(Category category, boolean income) {
        if (category.isIncome() != income)
            throw new IllegalArgumentException(income
                    ? "Income recurrences require an income category"
                    : "Expense recurrences require an expense category");
    }

    private void validateInstallments(RecurrenceType type, Integer installments, Integer payed) {
        if (type == RecurrenceType.INSTALLMENT
                && (installments == null || installments <= 0 || (payed != null && payed > installments))) {
            throw new CustomExceptions.InvalidInstallmentsException();
        }
    }
}
