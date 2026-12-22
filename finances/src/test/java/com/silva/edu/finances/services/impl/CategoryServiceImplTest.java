package com.silva.edu.finances.services.impl;

import com.silva.edu.finances.domain.catalog.DefaultCategories;
import com.silva.edu.finances.domain.dtos.request.AddCategoryRequestDTO;
import com.silva.edu.finances.domain.dtos.request.UpdateCategoryRequestDTO;
import com.silva.edu.finances.domain.dtos.response.CategoryResponseDTO;
import com.silva.edu.finances.domain.entities.Category;
import com.silva.edu.finances.domain.enums.CategoryClassification;
import com.silva.edu.finances.domain.enums.CategoryStatus;
import com.silva.edu.finances.infra.config.UserContext;
import com.silva.edu.finances.infra.exceptions.CustomExceptions;
import com.silva.edu.finances.repositories.CategoryRepository;
import com.silva.edu.finances.services.FinanceAccountService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CategoryServiceImplTest {
    @Mock private CategoryRepository repository;
    @Mock private CategoryDefaultSeeder defaultSeeder;
    @Mock private FinanceAccountService accountService;
    @InjectMocks private CategoryServiceImpl service;

    private final UUID userId = UUID.randomUUID();

    @AfterEach
    void clearUser() {
        UserContext.clear();
    }

    @Test
    void findAllOrdersIncomeFirstThenGoalDescendingThenTitle() {
        UserContext.setUser(userId);
        when(defaultSeeder.needsSeed(userId)).thenReturn(false);
        when(accountService.visibleUserIds()).thenReturn(Set.of(userId));
        when(repository.findAllByUserIdIn(any(), any())).thenReturn(Page.empty());

        service.findAll(0, 50);

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findAllByUserIdIn(any(), captor.capture());
        Sort sort = captor.getValue().getSort();
        assertThat(sort.getOrderFor("income").getDirection()).isEqualTo(Sort.Direction.DESC);
        assertThat(sort.getOrderFor("goal").getDirection()).isEqualTo(Sort.Direction.DESC);
        assertThat(sort.getOrderFor("title").getDirection()).isEqualTo(Sort.Direction.ASC);
    }

    @Test
    void shouldNotAllowUpdatingCategoryFromAnotherVisibleUser() {
        UserContext.setUser(userId);
        UUID other = UUID.randomUUID();
        Category category = new Category();
        category.setId(UUID.randomUUID());
        category.setUserId(other);
        when(repository.findById(category.getId())).thenReturn(Optional.of(category));
        when(accountService.visibleUserIds()).thenReturn(Set.of(userId, other));

        assertThatThrownBy(() -> service.delete(category.getId()))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class);
        verify(repository, never()).delete(any());
    }

    private Category category(UUID id, UUID owner, String title, boolean income, int goal,
                              CategoryClassification classification, String defaultKey, boolean customized) {
        Category category = new Category();
        category.setId(id);
        category.setUserId(owner);
        category.setTitle(title);
        category.setColor("#123456");
        category.setIncome(income);
        category.setGoal(goal);
        category.setClassification(classification);
        category.setDefaultKey(defaultKey);
        category.setCustomized(customized);
        category.setStatus(CategoryStatus.ACTIVE);
        return category;
    }

    @Test
    void saveCreatesCategoryApplyingIncomeGoalAndClassificationRules() {
        UserContext.setUser(userId);
        when(repository.save(any(Category.class))).thenAnswer(invocation -> invocation.getArgument(0));

        CategoryResponseDTO incomeResponse = service.save(
                new AddCategoryRequestDTO("Salário", "#00ff00", 80, null, true));
        CategoryResponseDTO expenseResponse = service.save(
                new AddCategoryRequestDTO("Lazer", "#ff00ff", 20, CategoryClassification.RECREATION, null));

        ArgumentCaptor<Category> captor = ArgumentCaptor.forClass(Category.class);
        verify(repository, times(2)).save(captor.capture());
        Category income = captor.getAllValues().get(0);
        assertThat(income.getTitle()).isEqualTo("Salário");
        assertThat(income.getColor()).isEqualTo("#00ff00");
        assertThat(income.isIncome()).isTrue();
        assertThat(income.getGoal()).isZero();
        assertThat(income.getClassification()).isEqualTo(CategoryClassification.ESSENTIAL);
        assertThat(income.getStatus()).isEqualTo(CategoryStatus.ACTIVE);
        assertThat(income.getUserId()).isEqualTo(userId);
        assertThat(incomeResponse.getTitle()).isEqualTo("Salário");
        assertThat(incomeResponse.isIncome()).isTrue();
        assertThat(incomeResponse.getGoal()).isZero();
        assertThat(incomeResponse.getDefaultKey()).isNull();

        Category expense = captor.getAllValues().get(1);
        assertThat(expense.isIncome()).isFalse();
        assertThat(expense.getGoal()).isEqualTo(20);
        assertThat(expense.getClassification()).isEqualTo(CategoryClassification.RECREATION);
        assertThat(expenseResponse.getGoal()).isEqualTo(20);
        assertThat(expenseResponse.getClassification()).isEqualTo(CategoryClassification.RECREATION);
    }

    @Test
    void findAllSeedsWhenNeededAndMapsCategories() {
        UserContext.setUser(userId);
        UUID firstId = UUID.randomUUID();
        UUID secondId = UUID.randomUUID();
        Category first = category(firstId, userId, "Mercado", false, 10,
                CategoryClassification.ESSENTIAL, "defaultCategory.food", false);
        Category second = category(secondId, userId, "Personalizada", false, 20,
                CategoryClassification.RECREATION, "defaultCategory.leisure", true);
        when(defaultSeeder.needsSeed(userId)).thenReturn(true);
        when(accountService.visibleUserIds()).thenReturn(Set.of(userId));
        when(repository.findAllByUserIdIn(any(), any())).thenReturn(new PageImpl<>(List.of(first, second)));

        Page<CategoryResponseDTO> result = service.findAll(1, 25);

        verify(defaultSeeder).seed(userId);
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findAllByUserIdIn(eq(Set.of(userId)), captor.capture());
        assertThat(captor.getValue().getPageNumber()).isEqualTo(1);
        assertThat(captor.getValue().getPageSize()).isEqualTo(25);
        assertThat(result.getContent()).hasSize(2);

        CategoryResponseDTO mappedFirst = result.getContent().get(0);
        assertThat(mappedFirst.getId()).isEqualTo(firstId);
        assertThat(mappedFirst.getTitle()).isEqualTo("Mercado");
        assertThat(mappedFirst.getColor()).isEqualTo("#123456");
        assertThat(mappedFirst.getGoal()).isEqualTo(10);
        assertThat(mappedFirst.isIncome()).isFalse();
        assertThat(mappedFirst.getClassification()).isEqualTo(CategoryClassification.ESSENTIAL);
        assertThat(mappedFirst.getDefaultKey()).isEqualTo("defaultCategory.food");

        CategoryResponseDTO mappedSecond = result.getContent().get(1);
        assertThat(mappedSecond.getTitle()).isEqualTo("Personalizada");
        assertThat(mappedSecond.getDefaultKey()).isNull();
    }

    @Test
    void findAllSkipsSeedingWhenNeededIsFalse() {
        UserContext.setUser(userId);
        when(defaultSeeder.needsSeed(userId)).thenReturn(false);
        when(accountService.visibleUserIds()).thenReturn(Set.of(userId));
        when(repository.findAllByUserIdIn(any(), any())).thenReturn(Page.empty());

        Page<CategoryResponseDTO> result = service.findAll(0, 10);

        assertThat(result).isEmpty();
        verify(defaultSeeder, never()).seed(any());
    }

    @Test
    void ensureInvestmentCategoryReturnsExistingCategory() {
        Category existing = category(UUID.randomUUID(), userId, "Investimentos", false, 0,
                CategoryClassification.INVESTMENT, DefaultCategories.INVESTMENT_KEY, false);
        when(defaultSeeder.needsSeed(userId)).thenReturn(false);
        when(repository.findFirstByUserIdAndClassification(userId, CategoryClassification.INVESTMENT))
                .thenReturn(Optional.of(existing));

        Category result = service.ensureInvestmentCategory(userId);

        assertThat(result).isSameAs(existing);
        verify(defaultSeeder, never()).seed(any());
        verify(repository, never()).save(any());
    }

    @Test
    void ensureInvestmentCategoryCreatesDefaultCategoryWithoutCatalogKeyWhenMissing() {
        when(defaultSeeder.needsSeed(userId)).thenReturn(true);
        when(repository.findFirstByUserIdAndClassification(userId, CategoryClassification.INVESTMENT))
                .thenReturn(Optional.empty());
        when(repository.save(any(Category.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Category result = service.ensureInvestmentCategory(userId);

        verify(defaultSeeder).seed(userId);
        ArgumentCaptor<Category> captor = ArgumentCaptor.forClass(Category.class);
        verify(repository).save(captor.capture());
        Category saved = captor.getValue();
        assertThat(saved.getTitle()).isEqualTo("Investimentos");
        assertThat(saved.getColor()).isEqualTo("#2563EB");
        assertThat(saved.isIncome()).isFalse();
        assertThat(saved.getClassification()).isEqualTo(CategoryClassification.INVESTMENT);
        assertThat(saved.getDefaultKey()).isNull();
        assertThat(saved.getGoal()).isZero();
        assertThat(saved.getStatus()).isEqualTo(CategoryStatus.ACTIVE);
        assertThat(saved.getUserId()).isEqualTo(userId);
        assertThat(result).isSameAs(saved);
    }

    @Test
    void findByIdMapsVisibleCategoryAndHidesDefaultKeyWhenCustomized() {
        UUID id = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        Category entity = category(id, other, "Minha categoria", false, 15,
                CategoryClassification.RECREATION, "defaultCategory.leisure", true);
        when(repository.findById(id)).thenReturn(Optional.of(entity));
        when(accountService.visibleUserIds()).thenReturn(Set.of(userId, other));

        CategoryResponseDTO response = service.findById(id);

        assertThat(response.getId()).isEqualTo(id);
        assertThat(response.getTitle()).isEqualTo("Minha categoria");
        assertThat(response.getGoal()).isEqualTo(15);
        assertThat(response.getClassification()).isEqualTo(CategoryClassification.RECREATION);
        assertThat(response.getDefaultKey()).isNull();
    }

    @Test
    void findByIdRejectsMissingOrInvisibleCategory() {
        UUID missing = UUID.randomUUID();
        UUID hiddenId = UUID.randomUUID();
        when(repository.findById(missing)).thenReturn(Optional.empty());
        when(repository.findById(hiddenId)).thenReturn(Optional.of(category(hiddenId, UUID.randomUUID(),
                "Oculta", false, 0, CategoryClassification.ESSENTIAL, null, false)));
        when(accountService.visibleUserIds()).thenReturn(Set.of(userId));

        assertThatThrownBy(() -> service.findById(missing))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("Category não encontrado: " + missing);
        assertThatThrownBy(() -> service.findById(hiddenId))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("Category não encontrado: " + hiddenId);
    }

    @Test
    void updateRenamesCatalogCategoryAndManagesCustomizedFlag() {
        UserContext.setUser(userId);
        UUID id = UUID.randomUUID();
        Category entity = category(id, userId, "Alimentação", false, 10,
                CategoryClassification.ESSENTIAL, "defaultCategory.food", false);
        when(repository.findById(id)).thenReturn(Optional.of(entity));
        when(accountService.visibleUserIds()).thenReturn(Set.of(userId));
        when(repository.save(any(Category.class))).thenAnswer(invocation -> invocation.getArgument(0));

        CategoryResponseDTO renamed = service.update(id,
                new UpdateCategoryRequestDTO("Comida", 15, "#111111", CategoryClassification.RECREATION, true));

        assertThat(entity.getTitle()).isEqualTo("Comida");
        assertThat(entity.getColor()).isEqualTo("#111111");
        assertThat(entity.isIncome()).isTrue();
        assertThat(entity.getGoal()).isZero();
        assertThat(entity.getClassification()).isEqualTo(CategoryClassification.RECREATION);
        assertThat(entity.isCustomized()).isTrue();
        assertThat(renamed.getTitle()).isEqualTo("Comida");
        assertThat(renamed.getDefaultKey()).isNull();
        assertThat(renamed.getGoal()).isZero();
        assertThat(renamed.isIncome()).isTrue();

        CategoryResponseDTO backToCatalog = service.update(id,
                new UpdateCategoryRequestDTO("Alimentação", 10, "#222222", null, null));

        assertThat(entity.getTitle()).isEqualTo("Alimentação");
        assertThat(entity.getColor()).isEqualTo("#222222");
        assertThat(entity.isIncome()).isTrue();
        assertThat(entity.getGoal()).isZero();
        assertThat(entity.getClassification()).isEqualTo(CategoryClassification.RECREATION);
        assertThat(entity.isCustomized()).isFalse();
        assertThat(backToCatalog.getDefaultKey()).isEqualTo("defaultCategory.food");
        verify(repository, times(2)).save(entity);
    }

    @Test
    void updateDefaultsClassificationAndGoalWhenRequestOmitsThem() {
        UserContext.setUser(userId);
        UUID id = UUID.randomUUID();
        Category entity = category(id, userId, "Custom", false, 5, null, null, false);
        when(repository.findById(id)).thenReturn(Optional.of(entity));
        when(accountService.visibleUserIds()).thenReturn(Set.of(userId));
        when(repository.save(any(Category.class))).thenAnswer(invocation -> invocation.getArgument(0));

        CategoryResponseDTO response = service.update(id,
                new UpdateCategoryRequestDTO("Custom", 30, "#333333", null, null));

        assertThat(entity.getTitle()).isEqualTo("Custom");
        assertThat(entity.isCustomized()).isFalse();
        assertThat(entity.isIncome()).isFalse();
        assertThat(entity.getGoal()).isEqualTo(30);
        assertThat(entity.getClassification()).isEqualTo(CategoryClassification.ESSENTIAL);
        assertThat(response.getClassification()).isEqualTo(CategoryClassification.ESSENTIAL);
        assertThat(response.getGoal()).isEqualTo(30);
    }

    @Test
    void updateRejectsCategoryOwnedByAnotherUser() {
        UserContext.setUser(userId);
        UUID id = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        Category entity = category(id, other, "Outra", false, 0,
                CategoryClassification.ESSENTIAL, null, false);
        when(repository.findById(id)).thenReturn(Optional.of(entity));
        when(accountService.visibleUserIds()).thenReturn(Set.of(userId, other));

        assertThatThrownBy(() -> service.update(id,
                new UpdateCategoryRequestDTO("Novo", 10, "#fff", null, null)))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("Category não encontrado: " + id);

        verify(repository, never()).save(any());
    }

    @Test
    void requireAccessibleReturnsVisibleCategoryAndRejectsHiddenOne() {
        UUID visibleId = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        Category visible = category(visibleId, other, "Visível", false, 0,
                CategoryClassification.ESSENTIAL, null, false);
        when(repository.findById(visibleId)).thenReturn(Optional.of(visible));
        when(accountService.visibleUserIds()).thenReturn(Set.of(other));

        assertThat(service.requireAccessible(visibleId)).isSameAs(visible);

        UUID hiddenId = UUID.randomUUID();
        Category hidden = category(hiddenId, UUID.randomUUID(), "Oculta", false, 0,
                CategoryClassification.ESSENTIAL, null, false);
        when(repository.findById(hiddenId)).thenReturn(Optional.of(hidden));
        when(accountService.visibleUserIds()).thenReturn(Set.of(userId));

        assertThatThrownBy(() -> service.requireAccessible(hiddenId))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("Category não encontrado: " + hiddenId);
    }

    @Test
    void deleteRemovesCategoryOwnedByCurrentUser() {
        UserContext.setUser(userId);
        UUID id = UUID.randomUUID();
        Category entity = category(id, userId, "Minha", false, 0,
                CategoryClassification.ESSENTIAL, null, false);
        when(repository.findById(id)).thenReturn(Optional.of(entity));
        when(accountService.visibleUserIds()).thenReturn(Set.of(userId));

        service.delete(id);

        verify(repository).delete(entity);
    }
}
