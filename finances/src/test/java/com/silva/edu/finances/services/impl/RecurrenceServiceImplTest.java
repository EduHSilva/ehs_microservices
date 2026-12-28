package com.silva.edu.finances.services.impl;

import com.silva.edu.finances.domain.dtos.request.AddRecurrenceRequestDTO;
import com.silva.edu.finances.domain.dtos.request.UpdateRecurrenceRequestDTO;
import com.silva.edu.finances.domain.dtos.response.FinanceAccountResponse;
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
import com.silva.edu.finances.services.FinanceAccountService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RecurrenceServiceImplTest {
    @Mock private RecurrenceRepository repository;
    @Mock private CategoryService categoryService;
    @Mock private TransactionRepository transactionRepository;
    @Mock private FinanceAccountService accountService;
    @Mock private RecurrenceMaterializer materializer;
    @Mock private CreditCardRepository creditCardRepository;
    @InjectMocks private RecurrenceServiceImpl service;

    private final UUID recurrenceId = UUID.randomUUID();

    @Test
    void updateChangesCategoryAndPropagatesToPendingOccurrences() {
        Recurrence recurrence = new Recurrence();
        recurrence.setId(recurrenceId);
        recurrence.setUserId(UUID.randomUUID());
        recurrence.setAccountId("ACC");
        recurrence.setCategory(category(false, "Antiga"));
        Category newCategory = category(true, "Salário");
        Transaction pending = new Transaction();
        pending.setId(UUID.randomUUID());
        pending.setStatus(TransactionStatus.PENDING);
        when(repository.findById(recurrenceId)).thenReturn(Optional.of(recurrence));
        when(categoryService.requireAccessible(newCategory.getId())).thenReturn(newCategory);
        when(repository.save(recurrence)).thenReturn(recurrence);
        when(transactionRepository.findAllByRecurrenceIdAndUserIdAndStatus(
                recurrenceId, recurrence.getUserId(), TransactionStatus.PENDING)).thenReturn(List.of(pending));

        service.update(recurrenceId, new UpdateRecurrenceRequestDTO(
                5, "Salário", null, null, BigDecimal.TEN, newCategory.getId(), true, null, null, false));

        assertThat(recurrence.getCategory()).isEqualTo(newCategory);
        assertThat(recurrence.isIncome()).isTrue();
        assertThat(pending.getCategory()).isSameAs(newCategory);
        assertThat(pending.isIncome()).isTrue();
        verify(transactionRepository).saveAll(List.of(pending));
    }

    @Test
    void updateWithCreditCardPropagatesCardToPendingOccurrences() {
        Recurrence recurrence = new Recurrence();
        recurrence.setId(recurrenceId);
        recurrence.setUserId(UUID.randomUUID());
        recurrence.setAccountId("ACC");
        recurrence.setCategory(category(false, "Mercado"));
        Transaction pending = new Transaction();
        pending.setId(UUID.randomUUID());
        pending.setStatus(TransactionStatus.PENDING);
        CreditCard card = new CreditCard();
        card.setId(UUID.randomUUID());
        card.setAccountId("ACC");
        card.setName("Cartão");
        when(repository.findById(recurrenceId)).thenReturn(Optional.of(recurrence));
        when(creditCardRepository.findById(card.getId())).thenReturn(Optional.of(card));
        when(repository.save(recurrence)).thenReturn(recurrence);
        when(transactionRepository.findAllByRecurrenceIdAndUserIdAndStatus(
                recurrenceId, recurrence.getUserId(), TransactionStatus.PENDING)).thenReturn(List.of(pending));

        service.update(recurrenceId, new UpdateRecurrenceRequestDTO(5, "Mercado", null, null, BigDecimal.TEN,
                null, false, null, card.getId(), false));

        assertThat(recurrence.getCreditCard()).isEqualTo(card);
        assertThat(pending.getCreditCard()).isSameAs(card);
        assertThat(pending.getEntryType()).isEqualTo(TransactionEntryType.CARD);
        verify(transactionRepository).saveAll(List.of(pending));
    }

    @Test
    void updateRejectsIncomeRecurrenceOnCard() {
        Recurrence recurrence = new Recurrence();
        recurrence.setId(recurrenceId);
        recurrence.setUserId(UUID.randomUUID());
        recurrence.setAccountId("ACC");
        Category mercado = category(false, "Mercado");
        recurrence.setCategory(mercado);
        when(repository.findById(recurrenceId)).thenReturn(Optional.of(recurrence));
        when(categoryService.requireAccessible(mercado.getId())).thenReturn(mercado);

        CreditCard card = new CreditCard();
        card.setId(UUID.randomUUID());
        card.setAccountId("ACC");

        // Mantendo a categoria de despesa e enviando income=true, a recorrência vira receita e o
        // vínculo com cartão (só despesa no v1) é rejeitado.
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.update(recurrenceId,
                        new UpdateRecurrenceRequestDTO(5, "Mercado", null, null, BigDecimal.TEN,
                                mercado.getId(), true, null, card.getId(), false)))
                .isInstanceOf(IllegalArgumentException.class);
        verify(repository, org.mockito.Mockito.never()).save(recurrence);
    }

    private Category category(boolean income, String title) {
        Category category = new Category();
        category.setId(UUID.randomUUID());
        category.setIncome(income);
        category.setTitle(title);
        return category;
    }

    private CreditCard card(UUID id, String accountId, String name) {
        CreditCard card = new CreditCard();
        card.setId(id);
        card.setAccountId(accountId);
        card.setName(name);
        return card;
    }

    private Recurrence newRecurrence(UUID id, String accountId, UUID userId, Category category, CreditCard card) {
        Recurrence recurrence = new Recurrence();
        recurrence.setId(id);
        recurrence.setAccountId(accountId);
        recurrence.setUserId(userId);
        recurrence.setCategory(category);
        recurrence.setCreditCard(card);
        recurrence.setTitle("Aluguel");
        recurrence.setDay(10);
        recurrence.setValue(BigDecimal.valueOf(100));
        recurrence.setIncome(category != null && category.isIncome());
        recurrence.setType(RecurrenceType.MONTH);
        recurrence.setStatus(RecurrenceStatus.ACTIVE);
        return recurrence;
    }

    @Test
    void saveUsesDefaultAccountAndCreatesActiveMonthlyRecurrence() {
        UUID owner = UUID.randomUUID();
        Category expense = category(false, "Moradia");
        when(accountService.getOrCreatePersonalDefault()).thenReturn("ACC-DEFAULT");
        when(categoryService.requireAccessible(expense.getId())).thenReturn(expense);
        when(accountService.ownerOf("ACC-DEFAULT")).thenReturn(owner);

        RecurrenceResponseDTO response = service.save(new AddRecurrenceRequestDTO(10, false, expense.getId(),
                RecurrenceType.MONTH, null, null, BigDecimal.valueOf(100), "Aluguel", "   ", null, null));

        verify(accountService).requireAccess("ACC-DEFAULT");
        ArgumentCaptor<Recurrence> captor = ArgumentCaptor.forClass(Recurrence.class);
        verify(repository).save(captor.capture());
        Recurrence saved = captor.getValue();
        assertThat(saved.getAccountId()).isEqualTo("ACC-DEFAULT");
        assertThat(saved.getUserId()).isEqualTo(owner);
        assertThat(saved.getStatus()).isEqualTo(RecurrenceStatus.ACTIVE);
        assertThat(saved.getCategory()).isSameAs(expense);
        assertThat(saved.getCreditCard()).isNull();
        assertThat(saved.getTitle()).isEqualTo("Aluguel");
        assertThat(saved.getDay()).isEqualTo(10);
        assertThat(saved.getValue()).isEqualByComparingTo(BigDecimal.valueOf(100));
        assertThat(saved.isIncome()).isFalse();
        assertThat(saved.getType()).isEqualTo(RecurrenceType.MONTH);
        assertThat(response.getAccountId()).isEqualTo("ACC-DEFAULT");
        assertThat(response.getStatus()).isEqualTo(RecurrenceStatus.ACTIVE);
        assertThat(response.getEntryType()).isEqualTo("NORMAL");
        assertThat(response.getCategory()).isEqualTo("Moradia");
        assertThat(response.getCategoryID()).isEqualTo(expense.getId());
    }

    @Test
    void saveRejectsDeletedStatus() {
        assertThatThrownBy(() -> service.save(new AddRecurrenceRequestDTO(10, false, UUID.randomUUID(),
                RecurrenceType.MONTH, null, null, BigDecimal.TEN, "Aluguel", " ACC-1 ",
                RecurrenceStatus.DELETED, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Recurrences cannot be created as DELETED");

        verify(accountService).requireAccess("ACC-1");
        verify(categoryService, never()).requireAccessible(any());
        verify(repository, never()).save(any());
        verify(accountService, never()).ownerOf(anyString());
    }

    @Test
    void saveValidatesInstallmentFields() {
        assertThatThrownBy(() -> service.save(new AddRecurrenceRequestDTO(10, false, UUID.randomUUID(),
                RecurrenceType.INSTALLMENT, null, null, BigDecimal.TEN, "Parcela", "ACC-1", null, null)))
                .isInstanceOf(CustomExceptions.InvalidInstallmentsException.class)
                .hasMessage("Para o tipo INSTALMENTS deve informar as parcelas");
        assertThatThrownBy(() -> service.save(new AddRecurrenceRequestDTO(10, false, UUID.randomUUID(),
                RecurrenceType.INSTALLMENT, 0, null, BigDecimal.TEN, "Parcela", "ACC-1", null, null)))
                .isInstanceOf(CustomExceptions.InvalidInstallmentsException.class);
        assertThatThrownBy(() -> service.save(new AddRecurrenceRequestDTO(10, false, UUID.randomUUID(),
                RecurrenceType.INSTALLMENT, 2, 3, BigDecimal.TEN, "Parcela", "ACC-1", null, null)))
                .isInstanceOf(CustomExceptions.InvalidInstallmentsException.class);

        verify(accountService, times(3)).requireAccess("ACC-1");
        verify(categoryService, never()).requireAccessible(any());
        verify(repository, never()).save(any());
    }

    @Test
    void saveRejectsCategoryDirectionMismatch() {
        Category expense = category(false, "Mercado");
        Category income = category(true, "Salário");
        when(categoryService.requireAccessible(expense.getId())).thenReturn(expense);
        when(categoryService.requireAccessible(income.getId())).thenReturn(income);

        assertThatThrownBy(() -> service.save(new AddRecurrenceRequestDTO(10, true, expense.getId(),
                RecurrenceType.MONTH, null, null, BigDecimal.TEN, "Errado", "ACC-1", null, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Income recurrences require an income category");
        assertThatThrownBy(() -> service.save(new AddRecurrenceRequestDTO(10, false, income.getId(),
                RecurrenceType.MONTH, null, null, BigDecimal.TEN, "Errado", "ACC-1", null, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Expense recurrences require an expense category");

        verify(accountService, never()).ownerOf(anyString());
        verify(repository, never()).save(any());
    }

    @Test
    void saveRejectsCardForIncomeRecurrence() {
        Category income = category(true, "Salário");
        when(categoryService.requireAccessible(income.getId())).thenReturn(income);

        assertThatThrownBy(() -> service.save(new AddRecurrenceRequestDTO(10, true, income.getId(),
                RecurrenceType.MONTH, null, null, BigDecimal.TEN, "Bônus", "ACC-1", null, UUID.randomUUID())))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Card recurrences must be expenses");

        verifyNoInteractions(creditCardRepository);
        verify(accountService, never()).ownerOf(anyString());
        verify(repository, never()).save(any());
    }

    @Test
    void saveRejectsCardNotFoundOrFromAnotherAccount() {
        Category expense = category(false, "Mercado");
        UUID cardId = UUID.randomUUID();
        when(categoryService.requireAccessible(expense.getId())).thenReturn(expense);
        when(creditCardRepository.findById(cardId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.save(new AddRecurrenceRequestDTO(10, false, expense.getId(),
                RecurrenceType.MONTH, null, null, BigDecimal.TEN, "Mercado", "ACC-1", null, cardId)))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("CreditCard não encontrado: " + cardId);

        when(creditCardRepository.findById(cardId)).thenReturn(Optional.of(card(cardId, "OTHER", "Outro")));
        assertThatThrownBy(() -> service.save(new AddRecurrenceRequestDTO(10, false, expense.getId(),
                RecurrenceType.MONTH, null, null, BigDecimal.TEN, "Mercado", "ACC-1", null, cardId)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Credit card does not belong to the informed account");

        verify(accountService, never()).ownerOf(anyString());
        verify(repository, never()).save(any());
    }

    @Test
    void saveWithCardResolvesOwnerAndUsesCardEntryType() {
        UUID owner = UUID.randomUUID();
        Category expense = category(false, "Mercado");
        UUID cardId = UUID.randomUUID();
        CreditCard card = card(cardId, "ACC-1", "Cartão");
        when(categoryService.requireAccessible(expense.getId())).thenReturn(expense);
        when(creditCardRepository.findById(cardId)).thenReturn(Optional.of(card));
        when(accountService.ownerOf("ACC-1")).thenReturn(owner);

        RecurrenceResponseDTO response = service.save(new AddRecurrenceRequestDTO(10, false, expense.getId(),
                RecurrenceType.MONTH, null, null, BigDecimal.valueOf(50), "Mercado", " ACC-1 ", null, cardId));

        verify(accountService, times(2)).requireAccess("ACC-1");
        ArgumentCaptor<Recurrence> captor = ArgumentCaptor.forClass(Recurrence.class);
        verify(repository).save(captor.capture());
        Recurrence saved = captor.getValue();
        assertThat(saved.getAccountId()).isEqualTo("ACC-1");
        assertThat(saved.getUserId()).isEqualTo(owner);
        assertThat(saved.getCreditCard()).isSameAs(card);
        assertThat(saved.getStatus()).isEqualTo(RecurrenceStatus.ACTIVE);
        assertThat(saved.getCategory()).isSameAs(expense);
        assertThat(response.getEntryType()).isEqualTo("CARD");
        assertThat(response.getCreditCardId()).isEqualTo(cardId);
        assertThat(response.getCreditCardName()).isEqualTo("Cartão");
    }

    @Test
    void deleteRemovesPendingOccurrencesAndDeletesRecurrence() {
        UUID owner = UUID.randomUUID();
        Recurrence recurrence = newRecurrence(recurrenceId, "ACC-1", owner, category(false, "Mercado"), null);
        when(repository.findById(recurrenceId)).thenReturn(Optional.of(recurrence));

        service.delete(recurrenceId);

        verify(accountService).requireAccess("ACC-1");
        verify(transactionRepository).deletePendingByRecurrence(recurrenceId, owner);
        verify(repository).delete(recurrence);
    }

    @Test
    void deleteRejectsMissingRecurrence() {
        when(repository.findById(recurrenceId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.delete(recurrenceId))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("Recurrence não encontrado: " + recurrenceId);

        verifyNoInteractions(transactionRepository);
        verifyNoInteractions(accountService);
    }

    @Test
    void findAllWithAccountMaterializesAndMapsPage() {
        Category category = category(false, "Mercado");
        category.setDefaultKey("defaultCategory.food");
        category.setCustomized(false);
        Recurrence recurrence = newRecurrence(recurrenceId, "ACC-1", UUID.randomUUID(), category, null);
        when(repository.findAllByAccountId(eq("ACC-1"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(recurrence)));

        Page<RecurrenceResponseDTO> result = service.findAll(2, 15, "ACC-1");

        verify(accountService).requireAccess("ACC-1");
        verify(materializer).materialize("ACC-1");
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findAllByAccountId(eq("ACC-1"), captor.capture());
        assertThat(captor.getValue().getPageNumber()).isEqualTo(2);
        assertThat(captor.getValue().getPageSize()).isEqualTo(15);
        assertThat(result.getContent()).hasSize(1);
        RecurrenceResponseDTO response = result.getContent().get(0);
        assertThat(response.getId()).isEqualTo(recurrenceId);
        assertThat(response.getTitle()).isEqualTo("Aluguel");
        assertThat(response.getCategory()).isEqualTo("Mercado");
        assertThat(response.getCategoryID()).isEqualTo(category.getId());
        assertThat(response.getCategoryKey()).isEqualTo("defaultCategory.food");
        assertThat(response.getAccountId()).isEqualTo("ACC-1");
        assertThat(response.getDay()).isEqualTo(10);
        assertThat(response.getValue()).isEqualByComparingTo(BigDecimal.valueOf(100));
        assertThat(response.isIncome()).isFalse();
        assertThat(response.getType()).isEqualTo(RecurrenceType.MONTH);
        assertThat(response.getStatus()).isEqualTo(RecurrenceStatus.ACTIVE);
        assertThat(response.getEntryType()).isEqualTo("NORMAL");
        assertThat(response.getCreditCardId()).isNull();
        assertThat(response.getCreditCardName()).isNull();
    }

    @Test
    void findAllWithoutAccountMaterializesAllAccountsAndQueriesAccessibleAccounts() {
        FinanceAccountResponse firstAccount = new FinanceAccountResponse("A1", "Conta 1", null,
                BigDecimal.ZERO, BigDecimal.ZERO, "BRL", "OWNER");
        FinanceAccountResponse secondAccount = new FinanceAccountResponse("A2", "Conta 2", null,
                BigDecimal.ZERO, BigDecimal.ZERO, "BRL", "OWNER");
        Recurrence recurrence = newRecurrence(recurrenceId, "A1", UUID.randomUUID(), null, null);
        when(accountService.listMine()).thenReturn(List.of(firstAccount, secondAccount));
        when(accountService.accessibleAccountIds()).thenReturn(List.of("A1", "A2"));
        when(repository.findAllByAccountIdIn(eq(List.of("A1", "A2")), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(recurrence)));

        Page<RecurrenceResponseDTO> byNull = service.findAll(0, 10, null);
        Page<RecurrenceResponseDTO> byBlank = service.findAll(0, 10, "   ");

        assertThat(byNull.getContent()).hasSize(1);
        assertThat(byNull.getContent().get(0).getAccountId()).isEqualTo("A1");
        assertThat(byBlank.getContent()).hasSize(1);
        verify(materializer, times(2)).materialize("A1");
        verify(materializer, times(2)).materialize("A2");
        verify(accountService, times(2)).accessibleAccountIds();
        verify(repository, times(2)).findAllByAccountIdIn(eq(List.of("A1", "A2")), any(Pageable.class));
        verify(accountService, never()).requireAccess(any());
    }

    @Test
    void findByIdReturnsAccountScopedAndLegacyRecurrences() {
        UUID owner = UUID.randomUUID();
        UUID scopedId = UUID.randomUUID();
        UUID legacyId = UUID.randomUUID();
        Recurrence scoped = newRecurrence(scopedId, "ACC-1", owner, category(false, "Mercado"), null);
        Recurrence legacy = newRecurrence(legacyId, null, owner, category(true, "Salário"), null);
        when(repository.findById(scopedId)).thenReturn(Optional.of(scoped));
        when(repository.findById(legacyId)).thenReturn(Optional.of(legacy));
        when(accountService.visibleUserIds()).thenReturn(Set.of(owner));

        RecurrenceResponseDTO scopedResponse = service.findById(scopedId);
        RecurrenceResponseDTO legacyResponse = service.findById(legacyId);

        verify(accountService).requireAccess("ACC-1");
        assertThat(scopedResponse.getCategory()).isEqualTo("Mercado");
        assertThat(scopedResponse.isIncome()).isFalse();
        assertThat(legacyResponse.getCategory()).isEqualTo("Salário");
        assertThat(legacyResponse.isIncome()).isTrue();
    }

    @Test
    void findByIdRejectsMissingAndHiddenLegacyRecurrence() {
        UUID missingId = UUID.randomUUID();
        UUID hiddenId = UUID.randomUUID();
        when(repository.findById(missingId)).thenReturn(Optional.empty());
        Recurrence hidden = newRecurrence(hiddenId, null, UUID.randomUUID(), null, null);
        when(repository.findById(hiddenId)).thenReturn(Optional.of(hidden));
        when(accountService.visibleUserIds()).thenReturn(Set.of(UUID.randomUUID()));

        assertThatThrownBy(() -> service.findById(missingId))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("Recurrence não encontrado: " + missingId);
        assertThatThrownBy(() -> service.findById(hiddenId))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("Recurrence não encontrado: " + hiddenId);

        verify(accountService, never()).requireAccess(any());
    }

    @Test
    void updateRejectsInvalidInstallmentsAndDeletedStatus() {
        Recurrence recurrence = newRecurrence(recurrenceId, "ACC-1", UUID.randomUUID(), null, null);
        recurrence.setType(RecurrenceType.INSTALLMENT);
        recurrence.setInstallments(2);
        when(repository.findById(recurrenceId)).thenReturn(Optional.of(recurrence));

        assertThatThrownBy(() -> service.update(recurrenceId, new UpdateRecurrenceRequestDTO(
                5, "Parcela", null, null, BigDecimal.TEN, null, null, null, null, false)))
                .isInstanceOf(CustomExceptions.InvalidInstallmentsException.class)
                .hasMessage("Para o tipo INSTALMENTS deve informar as parcelas");

        recurrence.setType(RecurrenceType.MONTH);
        recurrence.setInstallments(null);
        assertThatThrownBy(() -> service.update(recurrenceId, new UpdateRecurrenceRequestDTO(
                5, "Parcela", null, null, BigDecimal.TEN, null, null,
                RecurrenceStatus.DELETED, null, false)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Use the delete endpoint to remove a recurrence");

        verify(accountService, times(2)).requireAccess("ACC-1");
        verify(repository, never()).save(any());
        verifyNoInteractions(transactionRepository, creditCardRepository);
    }

    @Test
    void updateClearsCreditCardAndPropagatesNormalEntryType() {
        UUID owner = UUID.randomUUID();
        Category expense = category(false, "Mercado");
        CreditCard card = card(UUID.randomUUID(), "ACC-1", "Cartão");
        Recurrence recurrence = newRecurrence(recurrenceId, "ACC-1", owner, expense, card);
        when(repository.findById(recurrenceId)).thenReturn(Optional.of(recurrence));
        when(repository.save(recurrence)).thenReturn(recurrence);

        RecurrenceResponseDTO response = service.update(recurrenceId, new UpdateRecurrenceRequestDTO(
                7, "Mercado", null, null, BigDecimal.valueOf(80), null, null, null, null, true));

        assertThat(recurrence.getCreditCard()).isNull();
        assertThat(recurrence.getTitle()).isEqualTo("Mercado");
        assertThat(recurrence.getDay()).isEqualTo(7);
        assertThat(recurrence.getValue()).isEqualByComparingTo(BigDecimal.valueOf(80));
        assertThat(response.getEntryType()).isEqualTo("NORMAL");
        assertThat(response.getCreditCardId()).isNull();
        verify(transactionRepository).findAllByRecurrenceIdAndUserIdAndStatus(
                recurrenceId, owner, TransactionStatus.PENDING);
        verify(transactionRepository, never()).saveAll(any());
    }

    @Test
    void updateChangesCreditCardAndPropagatesCardEntryType() {
        UUID owner = UUID.randomUUID();
        Category expense = category(false, "Mercado");
        CreditCard oldCard = card(UUID.randomUUID(), "ACC-1", "Antigo");
        CreditCard newCard = card(UUID.randomUUID(), "ACC-1", "Novo");
        Recurrence recurrence = newRecurrence(recurrenceId, "ACC-1", owner, expense, oldCard);
        Transaction pending = new Transaction();
        pending.setId(UUID.randomUUID());
        pending.setStatus(TransactionStatus.PENDING);
        when(repository.findById(recurrenceId)).thenReturn(Optional.of(recurrence));
        when(creditCardRepository.findById(newCard.getId())).thenReturn(Optional.of(newCard));
        when(repository.save(recurrence)).thenReturn(recurrence);
        when(transactionRepository.findAllByRecurrenceIdAndUserIdAndStatus(
                recurrenceId, owner, TransactionStatus.PENDING)).thenReturn(List.of(pending));

        RecurrenceResponseDTO response = service.update(recurrenceId, new UpdateRecurrenceRequestDTO(
                7, "Mercado", null, null, BigDecimal.TEN, null, null, null, newCard.getId(), false));

        assertThat(recurrence.getCreditCard()).isSameAs(newCard);
        assertThat(pending.getCreditCard()).isSameAs(newCard);
        assertThat(pending.getEntryType()).isEqualTo(TransactionEntryType.CARD);
        verify(accountService, times(2)).requireAccess("ACC-1");
        verify(transactionRepository).saveAll(List.of(pending));
        assertThat(response.getCreditCardId()).isEqualTo(newCard.getId());
        assertThat(response.getCreditCardName()).isEqualTo("Novo");
        assertThat(response.getEntryType()).isEqualTo("CARD");
    }

    @Test
    void updateRejectsAddingCardToIncomeRecurrenceWithoutIncomeFlag() {
        Recurrence recurrence = newRecurrence(recurrenceId, "ACC-1", UUID.randomUUID(),
                category(true, "Salário"), null);
        when(repository.findById(recurrenceId)).thenReturn(Optional.of(recurrence));

        assertThatThrownBy(() -> service.update(recurrenceId, new UpdateRecurrenceRequestDTO(
                5, "Salário", null, null, BigDecimal.TEN, null, null, null, UUID.randomUUID(), false)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Card recurrences must be expenses");

        verifyNoInteractions(creditCardRepository);
        verify(repository, never()).save(any());
    }

    @Test
    void updateRejectsIncomingCategoryThatTurnsCardRecurrenceIntoIncome() {
        Category expense = category(false, "Mercado");
        Category income = category(true, "Salário");
        CreditCard card = card(UUID.randomUUID(), "ACC-1", "Cartão");
        Recurrence recurrence = newRecurrence(recurrenceId, "ACC-1", UUID.randomUUID(), expense, card);
        when(repository.findById(recurrenceId)).thenReturn(Optional.of(recurrence));
        when(categoryService.requireAccessible(income.getId())).thenReturn(income);

        assertThatThrownBy(() -> service.update(recurrenceId, new UpdateRecurrenceRequestDTO(
                5, "Salário", null, null, BigDecimal.TEN, income.getId(), true, null, null, false)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Card recurrences must be expenses");

        verify(categoryService).requireAccessible(income.getId());
        verify(creditCardRepository, never()).findById(any());
        verify(repository, never()).save(any());
    }

    @Test
    void updateRejectsMissingOrForeignCard() {
        Category expense = category(false, "Mercado");
        Recurrence recurrence = newRecurrence(recurrenceId, "ACC-1", UUID.randomUUID(), expense, null);
        UUID cardId = UUID.randomUUID();
        UpdateRecurrenceRequestDTO request = new UpdateRecurrenceRequestDTO(
                5, "Mercado", null, null, BigDecimal.TEN, null, null, null, cardId, false);
        when(repository.findById(recurrenceId)).thenReturn(Optional.of(recurrence));
        when(creditCardRepository.findById(cardId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.update(recurrenceId, request))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("CreditCard não encontrado: " + cardId);

        when(creditCardRepository.findById(cardId)).thenReturn(Optional.of(card(cardId, "OTHER", "Outro")));
        assertThatThrownBy(() -> service.update(recurrenceId, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Credit card does not belong to the informed account");

        verify(repository, never()).save(any());
    }

    @Test
    void updateChangesIncomeWhenCategoryIsNullAndUpdatesStatus() {
        UUID owner = UUID.randomUUID();
        Recurrence recurrence = newRecurrence(recurrenceId, "ACC-1", owner, null, null);
        recurrence.setIncome(false);
        when(repository.findById(recurrenceId)).thenReturn(Optional.of(recurrence));
        when(repository.save(recurrence)).thenReturn(recurrence);

        RecurrenceResponseDTO response = service.update(recurrenceId, new UpdateRecurrenceRequestDTO(
                12, "Novo título", null, null, BigDecimal.valueOf(30), null, true,
                RecurrenceStatus.PENDING, null, false));

        assertThat(recurrence.isIncome()).isTrue();
        assertThat(recurrence.getTitle()).isEqualTo("Novo título");
        assertThat(recurrence.getDay()).isEqualTo(12);
        assertThat(recurrence.getValue()).isEqualByComparingTo(BigDecimal.valueOf(30));
        assertThat(recurrence.getStatus()).isEqualTo(RecurrenceStatus.PENDING);
        assertThat(response.isIncome()).isTrue();
        assertThat(response.getStatus()).isEqualTo(RecurrenceStatus.PENDING);
        verify(transactionRepository, never()).findAllByRecurrenceIdAndUserIdAndStatus(
                any(), any(), any());
    }

    @Test
    void confirmRejectsNonPendingRecurrenceAndInvalidValue() {
        Recurrence recurrence = newRecurrence(recurrenceId, "ACC-1", UUID.randomUUID(), null, null);
        recurrence.setStatus(RecurrenceStatus.ACTIVE);
        when(repository.findById(recurrenceId)).thenReturn(Optional.of(recurrence));

        assertThatThrownBy(() -> service.confirm(recurrenceId, BigDecimal.TEN))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Only pending recurrences can be confirmed");

        recurrence.setStatus(RecurrenceStatus.PENDING);
        recurrence.setValue(null);
        assertThatThrownBy(() -> service.confirm(recurrenceId, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Recurrence value must be greater than zero");
        assertThatThrownBy(() -> service.confirm(recurrenceId, BigDecimal.ZERO))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Recurrence value must be greater than zero");

        verify(accountService, times(3)).requireAccess("ACC-1");
        verifyNoInteractions(transactionRepository);
        verify(repository, never()).save(any());
    }

    @Test
    void confirmCreatesOccurrenceForPendingRecurrence() {
        UUID owner = UUID.randomUUID();
        Category category = category(false, "Moradia");
        Recurrence recurrence = newRecurrence(recurrenceId, "ACC-1", owner, category, null);
        recurrence.setStatus(RecurrenceStatus.PENDING);
        recurrence.setDay(5);
        recurrence.setTitle("Aluguel");
        recurrence.setValue(BigDecimal.valueOf(100));
        when(repository.findById(recurrenceId)).thenReturn(Optional.of(recurrence));
        when(repository.save(recurrence)).thenReturn(recurrence);
        when(transactionRepository.findRecurrenceOccurrences(eq(recurrenceId), eq(owner),
                any(Date.class), any(Date.class))).thenReturn(List.of());
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));
        LocalDate now = LocalDate.now(ZoneOffset.UTC);
        YearMonth month = YearMonth.from(now);
        LocalDate due = month.atDay(Math.min(5, month.lengthOfMonth()));

        RecurrenceResponseDTO response = service.confirm(recurrenceId, BigDecimal.valueOf(120));

        ArgumentCaptor<Date> startCaptor = ArgumentCaptor.forClass(Date.class);
        ArgumentCaptor<Date> endCaptor = ArgumentCaptor.forClass(Date.class);
        verify(transactionRepository).findRecurrenceOccurrences(eq(recurrenceId), eq(owner),
                startCaptor.capture(), endCaptor.capture());
        assertThat(startCaptor.getValue()).isEqualTo(
                Date.from(month.atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant()));
        assertThat(endCaptor.getValue()).isEqualTo(
                Date.from(month.plusMonths(1).atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant()));

        ArgumentCaptor<Transaction> txCaptor = ArgumentCaptor.forClass(Transaction.class);
        verify(transactionRepository).save(txCaptor.capture());
        Transaction occurrence = txCaptor.getValue();
        assertThat(occurrence.getUserId()).isEqualTo(owner);
        assertThat(occurrence.getAccountId()).isEqualTo("ACC-1");
        assertThat(occurrence.getTitle()).isEqualTo("Aluguel");
        assertThat(occurrence.isIncome()).isFalse();
        assertThat(occurrence.getCategory()).isSameAs(category);
        assertThat(occurrence.getRecurrence()).isSameAs(recurrence);
        assertThat(occurrence.getExecutionDate()).isEqualTo(
                Date.from(due.atStartOfDay(ZoneOffset.UTC).toInstant()));
        assertThat(occurrence.getCreditCard()).isNull();
        assertThat(occurrence.getEntryType()).isEqualTo(TransactionEntryType.NORMAL);
        assertThat(occurrence.getValue()).isEqualByComparingTo(BigDecimal.valueOf(120));
        assertThat(occurrence.getStatus()).isEqualTo(TransactionStatus.OK);

        assertThat(recurrence.getStatus()).isEqualTo(RecurrenceStatus.ACTIVE);
        assertThat(recurrence.getValue()).isEqualByComparingTo(BigDecimal.valueOf(100));
        assertThat(response.getStatus()).isEqualTo(RecurrenceStatus.ACTIVE);
        assertThat(response.getValue()).isEqualByComparingTo(BigDecimal.valueOf(100));
        verify(repository).save(recurrence);
    }

    @Test
    void confirmReusesExistingPendingOccurrence() {
        UUID owner = UUID.randomUUID();
        Category category = category(false, "Moradia");
        Recurrence recurrence = newRecurrence(recurrenceId, "ACC-1", owner, category, null);
        recurrence.setStatus(RecurrenceStatus.PENDING);
        Transaction confirmed = new Transaction();
        confirmed.setId(UUID.randomUUID());
        confirmed.setStatus(TransactionStatus.OK);
        Transaction pending = new Transaction();
        pending.setId(UUID.randomUUID());
        pending.setStatus(TransactionStatus.PENDING);
        pending.setValue(BigDecimal.ONE);
        when(repository.findById(recurrenceId)).thenReturn(Optional.of(recurrence));
        when(repository.save(recurrence)).thenReturn(recurrence);
        when(transactionRepository.findRecurrenceOccurrences(eq(recurrenceId), eq(owner),
                any(Date.class), any(Date.class))).thenReturn(List.of(confirmed, pending));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        RecurrenceResponseDTO response = service.confirm(recurrenceId, null);

        verify(transactionRepository).save(pending);
        verify(transactionRepository, never()).save(confirmed);
        assertThat(pending.getValue()).isEqualByComparingTo(BigDecimal.valueOf(100));
        assertThat(pending.getStatus()).isEqualTo(TransactionStatus.OK);
        assertThat(recurrence.getStatus()).isEqualTo(RecurrenceStatus.ACTIVE);
        assertThat(response.getStatus()).isEqualTo(RecurrenceStatus.ACTIVE);
        verify(repository).save(recurrence);
    }

    @Test
    void confirmDoesNotDuplicateWhenMonthAlreadyConfirmed() {
        UUID owner = UUID.randomUUID();
        Recurrence recurrence = newRecurrence(recurrenceId, "ACC-1", owner, category(false, "Moradia"), null);
        recurrence.setStatus(RecurrenceStatus.PENDING);
        Transaction confirmed = new Transaction();
        confirmed.setId(UUID.randomUUID());
        confirmed.setStatus(TransactionStatus.OK);
        when(repository.findById(recurrenceId)).thenReturn(Optional.of(recurrence));
        when(repository.save(recurrence)).thenReturn(recurrence);
        when(transactionRepository.findRecurrenceOccurrences(eq(recurrenceId), eq(owner),
                any(Date.class), any(Date.class))).thenReturn(List.of(confirmed));

        RecurrenceResponseDTO response = service.confirm(recurrenceId, BigDecimal.valueOf(150));

        verify(transactionRepository, never()).save(any());
        verify(repository).save(recurrence);
        assertThat(recurrence.getStatus()).isEqualTo(RecurrenceStatus.ACTIVE);
        assertThat(recurrence.getValue()).isEqualByComparingTo(BigDecimal.valueOf(100));
        assertThat(response.getStatus()).isEqualTo(RecurrenceStatus.ACTIVE);
    }

    @Test
    void confirmInstallmentFinishesAndMarksPayed() {
        UUID owner = UUID.randomUUID();
        CreditCard card = card(UUID.randomUUID(), "ACC-1", "Cartão");
        Recurrence recurrence = newRecurrence(recurrenceId, "ACC-1", owner,
                category(false, "Mercado"), card);
        recurrence.setStatus(RecurrenceStatus.PENDING);
        recurrence.setType(RecurrenceType.INSTALLMENT);
        recurrence.setInstallments(2);
        recurrence.setPayed(1);
        recurrence.setValue(BigDecimal.valueOf(50));
        when(repository.findById(recurrenceId)).thenReturn(Optional.of(recurrence));
        when(repository.save(recurrence)).thenReturn(recurrence);
        when(transactionRepository.findRecurrenceOccurrences(eq(recurrenceId), eq(owner),
                any(Date.class), any(Date.class))).thenReturn(List.of());
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        RecurrenceResponseDTO response = service.confirm(recurrenceId, null);

        ArgumentCaptor<Transaction> captor = ArgumentCaptor.forClass(Transaction.class);
        verify(transactionRepository).save(captor.capture());
        Transaction occurrence = captor.getValue();
        assertThat(occurrence.getCreditCard()).isSameAs(card);
        assertThat(occurrence.getEntryType()).isEqualTo(TransactionEntryType.CARD);
        assertThat(occurrence.getStatus()).isEqualTo(TransactionStatus.OK);
        assertThat(occurrence.getValue()).isEqualByComparingTo(BigDecimal.valueOf(50));
        assertThat(recurrence.getPayed()).isEqualTo(2);
        assertThat(recurrence.getStatus()).isEqualTo(RecurrenceStatus.PAYED);
        assertThat(response.getStatus()).isEqualTo(RecurrenceStatus.PAYED);
        assertThat(response.getPayed()).isEqualTo(2);
        verify(repository).save(recurrence);
    }

    @Test
    void confirmInstallmentIncrementsWithoutFinishing() {
        UUID owner = UUID.randomUUID();
        Recurrence recurrence = newRecurrence(recurrenceId, "ACC-1", owner,
                category(false, "Mercado"), null);
        recurrence.setStatus(RecurrenceStatus.PENDING);
        recurrence.setType(RecurrenceType.INSTALLMENT);
        recurrence.setInstallments(3);
        recurrence.setPayed(0);
        recurrence.setValue(BigDecimal.valueOf(50));
        when(repository.findById(recurrenceId)).thenReturn(Optional.of(recurrence));
        when(repository.save(recurrence)).thenReturn(recurrence);
        when(transactionRepository.findRecurrenceOccurrences(eq(recurrenceId), eq(owner),
                any(Date.class), any(Date.class))).thenReturn(List.of());
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));

        RecurrenceResponseDTO response = service.confirm(recurrenceId, BigDecimal.valueOf(60));

        ArgumentCaptor<Transaction> captor = ArgumentCaptor.forClass(Transaction.class);
        verify(transactionRepository).save(captor.capture());
        Transaction occurrence = captor.getValue();
        assertThat(occurrence.getValue()).isEqualByComparingTo(BigDecimal.valueOf(60));
        assertThat(occurrence.getEntryType()).isEqualTo(TransactionEntryType.NORMAL);
        assertThat(occurrence.getCreditCard()).isNull();
        assertThat(recurrence.getPayed()).isEqualTo(1);
        assertThat(recurrence.getStatus()).isEqualTo(RecurrenceStatus.ACTIVE);
        assertThat(response.getPayed()).isEqualTo(1);
        assertThat(response.getStatus()).isEqualTo(RecurrenceStatus.ACTIVE);
    }
}
