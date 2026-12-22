package com.silva.edu.finances.services.impl;

import com.silva.edu.finances.domain.catalog.DefaultCategories;
import com.silva.edu.finances.domain.catalog.DefaultCategories.DefaultCategory;
import com.silva.edu.finances.domain.entities.Category;
import com.silva.edu.finances.domain.enums.CategoryClassification;
import com.silva.edu.finances.domain.enums.CategoryStatus;
import com.silva.edu.finances.repositories.CategoryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CategoryDefaultSeederTest {

    @Mock
    private CategoryRepository repository;

    @Mock
    private PlatformTransactionManager transactionManager;

    private CategoryDefaultSeeder seeder;

    private final UUID userId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        seeder = new CategoryDefaultSeeder(repository, transactionManager);
    }

    private static Object[] row(UUID id, String title, boolean income, String status, String defaultKey) {
        return new Object[]{id, title, income, status, defaultKey};
    }

    private List<Object[]> rowsWithKnownKeysExcept(String excludedKey) {
        List<Object[]> rows = new ArrayList<>();
        for (DefaultCategory entry : DefaultCategories.ALL) {
            if (entry.key().equals(excludedKey)) continue;
            rows.add(row(UUID.randomUUID(), entry.title(), entry.income(), CategoryStatus.ACTIVE.name(), entry.key()));
        }
        return rows;
    }

    private void stubTransaction() {
        when(transactionManager.getTransaction(any(TransactionDefinition.class)))
                .thenReturn(new SimpleTransactionStatus());
    }

    @Test
    void needsSeedReturnsTrueWhenAnyDefaultKeyIsMissing() {
        List<Object[]> rows = rowsWithKnownKeysExcept("defaultCategory.other");
        rows.add(row(UUID.randomUUID(), "Categoria livre", false, CategoryStatus.ACTIVE.name(), null));
        when(repository.findSeedStateByUserId(userId)).thenReturn(rows);

        assertThat(seeder.needsSeed(userId)).isTrue();
        verify(repository).findSeedStateByUserId(userId);
    }

    @Test
    void needsSeedReturnsFalseWhenAllDefaultKeysAreKnown() {
        List<Object[]> rows = rowsWithKnownKeysExcept(null);
        rows.add(row(UUID.randomUUID(), "Outra categoria", false, CategoryStatus.ACTIVE.name(), null));
        when(repository.findSeedStateByUserId(userId)).thenReturn(rows);

        assertThat(seeder.needsSeed(userId)).isFalse();
    }

    @Test
    void needsSeedReturnsTrueWhenUserHasNoCategories() {
        when(repository.findSeedStateByUserId(userId)).thenReturn(List.of());

        assertThat(seeder.needsSeed(userId)).isTrue();
    }

    @Test
    void seedDoesNothingWhenAlreadySeeded() {
        when(repository.findSeedStateByUserId(userId)).thenReturn(rowsWithKnownKeysExcept(null));

        seeder.seed(userId);

        verify(repository, times(1)).findSeedStateByUserId(userId);
        verifyNoInteractions(transactionManager);
        verify(repository, never()).save(any());
        verify(repository, never()).findById(any());
    }

    @Test
    void seedCreatesMissingDefaultsAndLinksMatchingActiveCategories() {
        UUID existingFoodId = UUID.randomUUID();
        UUID existingHealthId = UUID.randomUUID();
        UUID deletedLeisureId = UUID.randomUUID();
        UUID wrongIncomeFreelanceId = UUID.randomUUID();

        List<Object[]> rows = new ArrayList<>();
        rows.add(row(UUID.randomUUID(), "Salário", true, CategoryStatus.ACTIVE.name(),
                "defaultCategory.salary"));
        rows.add(row(existingFoodId, "  ALIMENTACAO  ", false, CategoryStatus.ACTIVE.name(), null));
        rows.add(row(existingHealthId, "saúde", false, CategoryStatus.ACTIVE.name(), null));
        rows.add(row(deletedLeisureId, "Lazer", false, CategoryStatus.DELETED.name(), null));
        rows.add(row(wrongIncomeFreelanceId, "Freelance", false, CategoryStatus.ACTIVE.name(), null));
        rows.add(row(UUID.randomUUID(), null, false, CategoryStatus.ACTIVE.name(), null));
        when(repository.findSeedStateByUserId(userId)).thenReturn(rows);
        stubTransaction();

        Category existingFood = new Category();
        existingFood.setId(existingFoodId);
        existingFood.setUserId(userId);
        existingFood.setTitle("Alimentação");
        existingFood.setIncome(false);
        existingFood.setStatus(CategoryStatus.ACTIVE);
        existingFood.setDefaultKey(null);
        existingFood.setCustomized(true);
        existingFood.setClassification(CategoryClassification.RECREATION);
        existingFood.setGoal(7);
        when(repository.findById(existingFoodId)).thenReturn(Optional.of(existingFood));

        Category existingHealth = new Category();
        existingHealth.setId(existingHealthId);
        existingHealth.setUserId(userId);
        existingHealth.setTitle("Saúde");
        existingHealth.setIncome(false);
        existingHealth.setStatus(CategoryStatus.ACTIVE);
        existingHealth.setDefaultKey(null);
        existingHealth.setClassification(null);
        when(repository.findById(existingHealthId)).thenReturn(Optional.of(existingHealth));

        when(repository.save(any(Category.class))).thenAnswer(invocation -> invocation.getArgument(0));

        seeder.seed(userId);

        verify(repository, times(3)).findSeedStateByUserId(userId);
        verify(repository).findById(existingFoodId);
        verify(repository).findById(existingHealthId);
        verify(repository, never()).findById(deletedLeisureId);
        verify(repository, never()).findById(wrongIncomeFreelanceId);

        ArgumentCaptor<TransactionDefinition> definitionCaptor =
                ArgumentCaptor.forClass(TransactionDefinition.class);
        verify(transactionManager).getTransaction(definitionCaptor.capture());
        assertThat(definitionCaptor.getValue().getPropagationBehavior())
                .isEqualTo(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        verify(transactionManager).commit(any(TransactionStatus.class));
        verify(transactionManager, never()).rollback(any(TransactionStatus.class));

        ArgumentCaptor<Category> savedCaptor = ArgumentCaptor.forClass(Category.class);
        verify(repository, times(15)).save(savedCaptor.capture());
        List<Category> saved = savedCaptor.getAllValues();

        List<String> expectedKeys = DefaultCategories.ALL.stream()
                .filter(entry -> !entry.key().equals("defaultCategory.salary"))
                .map(DefaultCategory::key)
                .toList();
        assertThat(saved).extracting(Category::getDefaultKey)
                .containsExactlyInAnyOrderElementsOf(expectedKeys);
        assertThat(saved).allSatisfy(category -> assertThat(category.getUserId()).isEqualTo(userId));

        assertThat(existingFood.getDefaultKey()).isEqualTo("defaultCategory.food");
        assertThat(existingFood.getTitle()).isEqualTo("Alimentação");
        assertThat(existingFood.getClassification()).isEqualTo(CategoryClassification.RECREATION);
        assertThat(existingFood.isCustomized()).isTrue();
        assertThat(existingFood.getGoal()).isEqualTo(7);
        assertThat(existingHealth.getDefaultKey()).isEqualTo("defaultCategory.health");
        assertThat(existingHealth.getClassification()).isNull();

        for (Category category : saved) {
            if (category == existingFood || category == existingHealth) continue;
            DefaultCategory entry = DefaultCategories.findByKey(category.getDefaultKey()).orElseThrow();
            assertThat(category.getTitle()).isEqualTo(entry.title());
            assertThat(category.getColor()).isEqualTo(entry.color());
            assertThat(category.isIncome()).isEqualTo(entry.income());
            assertThat(category.getClassification()).isEqualTo(entry.classification());
            assertThat(category.getStatus()).isEqualTo(CategoryStatus.ACTIVE);
            assertThat(category.getGoal()).isZero();
            assertThat(category.isCustomized()).isFalse();
            assertThat(category.getId()).isNull();
        }
    }

    @Test
    void seedDoesNotLinkExistingCategoryWhenReferenceDisappeared() {
        UUID targetId = UUID.randomUUID();
        List<Object[]> rows = rowsWithKnownKeysExcept(DefaultCategories.INVESTMENT_KEY);
        rows.add(row(targetId, "Investimentos", false, CategoryStatus.ACTIVE.name(), null));
        when(repository.findSeedStateByUserId(userId)).thenReturn(rows);
        stubTransaction();
        when(repository.findById(targetId)).thenReturn(Optional.empty());

        seeder.seed(userId);

        verify(repository, times(3)).findSeedStateByUserId(userId);
        verify(repository).findById(targetId);
        verify(repository, never()).save(any());
        verify(transactionManager).commit(any(TransactionStatus.class));
        verify(transactionManager, never()).rollback(any(TransactionStatus.class));
    }

    @Test
    void seedRollsBackWhenSavingFails() {
        when(repository.findSeedStateByUserId(userId)).thenReturn(rowsWithKnownKeysExcept(DefaultCategories.INVESTMENT_KEY));
        stubTransaction();
        when(repository.save(any(Category.class))).thenThrow(new IllegalStateException("database unavailable"));

        assertThatThrownBy(() -> seeder.seed(userId))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("database unavailable");

        verify(transactionManager).rollback(any(TransactionStatus.class));
        verify(transactionManager, never()).commit(any(TransactionStatus.class));
    }
}
