package com.silva.edu.finances;

import com.silva.edu.finances.domain.entities.Category;
import com.silva.edu.finances.domain.entities.CreditCard;
import com.silva.edu.finances.domain.entities.Recurrence;
import com.silva.edu.finances.domain.entities.Transaction;
import com.silva.edu.finances.domain.enums.CardStatus;
import com.silva.edu.finances.domain.enums.CategoryClassification;
import com.silva.edu.finances.domain.enums.CategoryStatus;
import com.silva.edu.finances.domain.enums.RecurrenceStatus;
import com.silva.edu.finances.domain.enums.RecurrenceType;
import com.silva.edu.finances.domain.enums.TransactionEntryType;
import com.silva.edu.finances.domain.enums.TransactionStatus;
import com.silva.edu.finances.repositories.CategoryRepository;
import com.silva.edu.finances.repositories.CreditCardRepository;
import com.silva.edu.finances.repositories.RecurrenceRepository;
import com.silva.edu.finances.repositories.TransactionRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
class SoftDeleteHistoryIntegrationTest {
    @Autowired CreditCardRepository cards;
    @Autowired CategoryRepository categories;
    @Autowired RecurrenceRepository recurrences;
    @Autowired TransactionRepository transactions;
    @Autowired EntityManager entityManager;

    @Test
    void cardSoftDeleteKeepsPurchaseHistoryAndHidesCardFromActiveList() {
        UUID user = UUID.randomUUID();
        String accountId = "ACC-" + user;
        CreditCard card = new CreditCard();
        card.setUserId(user);
        card.setAccountId(accountId);
        card.setName("Cartão histórico");
        card.setCardLimit(BigDecimal.valueOf(5000));
        card.setClosingDay(5);
        card.setDueDay(10);
        card.setStatus(CardStatus.ACTIVE);
        cards.saveAndFlush(card);

        Transaction purchase = new Transaction();
        purchase.setUserId(user);
        purchase.setAccountId(accountId);
        purchase.setTitle("Compra antiga");
        purchase.setValue(BigDecimal.valueOf(15));
        purchase.setIncome(false);
        purchase.setEntryType(TransactionEntryType.CARD);
        purchase.setStatus(TransactionStatus.OK);
        purchase.setExecutionDate(new Date());
        purchase.setCreditCard(card);
        transactions.saveAndFlush(purchase);

        card.setStatus(CardStatus.DELETED);
        cards.saveAndFlush(card);

        assertThat(cards.findAllByAccountIdAndStatus(accountId, CardStatus.ACTIVE)).isEmpty();
        Transaction reloaded = transactions.findById(purchase.getId()).orElseThrow();
        assertThat(reloaded.getCreditCard()).isNotNull();
        assertThat(reloaded.getCreditCard().getId()).isEqualTo(card.getId());
        assertThat(reloaded.getCreditCard().getName()).isEqualTo("Cartão histórico");
    }

    @Test
    void categorySoftDeleteKeepsReferenceOnOldTransactionsAndHidesFromActiveQueries() {
        UUID user = UUID.randomUUID();
        Category category = new Category();
        category.setUserId(user);
        category.setTitle("Categoria histórica");
        category.setColor("#112233");
        category.setIncome(false);
        category.setGoal(0);
        category.setStatus(CategoryStatus.ACTIVE);
        category.setClassification(CategoryClassification.ESSENTIAL);
        categories.saveAndFlush(category);

        Transaction old = new Transaction();
        old.setUserId(user);
        old.setAccountId("ACC-" + user);
        old.setTitle("Lançamento antigo");
        old.setValue(BigDecimal.TEN);
        old.setIncome(false);
        old.setEntryType(TransactionEntryType.NORMAL);
        old.setStatus(TransactionStatus.OK);
        old.setExecutionDate(new Date());
        old.setCategory(category);
        transactions.saveAndFlush(old);

        entityManager.flush();
        entityManager.clear();
        categories.delete(categories.findById(category.getId()).orElseThrow());
        categories.flush();

        Transaction reloaded = transactions.findById(old.getId()).orElseThrow();
        assertThat(reloaded.getCategory()).isNotNull();
        assertThat(reloaded.getCategory().getId()).isEqualTo(category.getId());
        assertThat(reloaded.getCategory().getTitle()).isEqualTo("Categoria histórica");
        assertThat(categories.findAllByUserIdIn(Set.of(user), PageRequest.of(0, 10)).getContent())
                .noneMatch(found -> found.getId().equals(category.getId()));
        assertThat(categories.findAllByUserIdAndIncomeTrueOrderByTitleAsc(user)).isEmpty();
        assertThat(categories.findFirstByUserIdAndClassification(user, CategoryClassification.ESSENTIAL)).isEmpty();
    }

    @Test
    void investmentCategoryLookupIgnoresIncomeCategories() {
        UUID user = UUID.randomUUID();
        Category incomeInvestment = new Category();
        incomeInvestment.setUserId(user);
        incomeInvestment.setTitle("Resgate");
        incomeInvestment.setIncome(true);
        incomeInvestment.setGoal(0);
        incomeInvestment.setStatus(CategoryStatus.ACTIVE);
        incomeInvestment.setClassification(CategoryClassification.INVESTMENT);
        categories.saveAndFlush(incomeInvestment);

        Category expenseInvestment = new Category();
        expenseInvestment.setUserId(user);
        expenseInvestment.setTitle("Investimentos");
        expenseInvestment.setIncome(false);
        expenseInvestment.setGoal(0);
        expenseInvestment.setStatus(CategoryStatus.ACTIVE);
        expenseInvestment.setClassification(CategoryClassification.INVESTMENT);
        categories.saveAndFlush(expenseInvestment);

        Category found = categories.findFirstByUserIdAndClassification(user, CategoryClassification.INVESTMENT).orElseThrow();
        assertThat(found.getId()).isEqualTo(expenseInvestment.getId());
        assertThat(found.isIncome()).isFalse();

        UUID incomeOnlyUser = UUID.randomUUID();
        Category incomeOnly = new Category();
        incomeOnly.setUserId(incomeOnlyUser);
        incomeOnly.setTitle("Resgate");
        incomeOnly.setIncome(true);
        incomeOnly.setGoal(0);
        incomeOnly.setStatus(CategoryStatus.ACTIVE);
        incomeOnly.setClassification(CategoryClassification.INVESTMENT);
        categories.saveAndFlush(incomeOnly);
        assertThat(categories.findFirstByUserIdAndClassification(incomeOnlyUser, CategoryClassification.INVESTMENT)).isEmpty();
    }

    @Test
    void recurrencePendingFinderReturnsOnlyPendingOccurrences() {
        UUID user = UUID.randomUUID();
        String accountId = "ACC-" + user;
        Category category = new Category();
        category.setUserId(user);
        category.setTitle("Mercado");
        category.setIncome(false);
        category.setGoal(0);
        category.setStatus(CategoryStatus.ACTIVE);
        category.setClassification(CategoryClassification.ESSENTIAL);
        categories.saveAndFlush(category);

        Recurrence recurrence = new Recurrence();
        recurrence.setUserId(user);
        recurrence.setAccountId(accountId);
        recurrence.setTitle("Recorrência");
        recurrence.setDay(28);
        recurrence.setValue(BigDecimal.TEN);
        recurrence.setIncome(false);
        recurrence.setCategory(category);
        recurrence.setType(RecurrenceType.MONTH);
        recurrence.setStatus(RecurrenceStatus.ACTIVE);
        recurrences.saveAndFlush(recurrence);

        Transaction pending = occurrence(user, accountId, recurrence, category, TransactionStatus.PENDING);
        Transaction confirmed = occurrence(user, accountId, recurrence, category, TransactionStatus.OK);
        transactions.saveAllAndFlush(List.of(pending, confirmed));

        List<Transaction> result = transactions.findAllByRecurrenceIdAndUserIdAndStatus(
                recurrence.getId(), user, TransactionStatus.PENDING);

        assertThat(result).extracting(Transaction::getId).containsExactly(pending.getId());
    }

    private Transaction occurrence(UUID user, String accountId, Recurrence recurrence, Category category,
                                   TransactionStatus status) {
        Transaction transaction = new Transaction();
        transaction.setUserId(user);
        transaction.setAccountId(accountId);
        transaction.setTitle("Ocorrência");
        transaction.setValue(BigDecimal.TEN);
        transaction.setIncome(false);
        transaction.setEntryType(TransactionEntryType.NORMAL);
        transaction.setStatus(status);
        transaction.setExecutionDate(new Date());
        transaction.setRecurrence(recurrence);
        transaction.setCategory(category);
        return transaction;
    }
}
