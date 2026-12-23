package com.edu.silva.budgets.services;

import com.edu.silva.budgets.domain.dtos.responses.BudgetResponseDTO;
import com.edu.silva.budgets.domain.entities.Budget;
import com.edu.silva.budgets.domain.enums.BudgetStatus;
import com.edu.silva.budgets.domain.enums.PaymentStatus;
import com.edu.silva.budgets.infra.config.UserContext;
import com.edu.silva.budgets.repositories.BudgetRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.test.context.ActiveProfiles;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class BudgetSearchPersistenceTest {

    @Autowired
    private BudgetService service;

    @Autowired
    private BudgetRepository repository;

    private UUID userA;
    private UUID userB;

    @BeforeEach
    void setUp() {
        repository.deleteAll();
        userA = UUID.randomUUID();
        userB = UUID.randomUUID();
        UserContext.setUser(userA);

        save("Reforma cozinha", BudgetStatus.WAITING, PaymentStatus.PENDING, userA);
        save("Pintura da sala", BudgetStatus.APPROVED, PaymentStatus.PAID, userA);
        save("Reforma banheiro", BudgetStatus.WAITING, PaymentStatus.PENDING, userB);
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    private void save(String title, BudgetStatus status, PaymentStatus paymentStatus, UUID userId) {
        Budget budget = new Budget();
        budget.setTitle(title);
        budget.setStatus(status);
        budget.setPaymentStatus(paymentStatus);
        budget.setUserId(userId);
        repository.saveAndFlush(budget);
    }

    private Page<BudgetResponseDTO> findAll(String title, String status, String paymentStatus) {
        return service.findAll(0, 10, title, status, paymentStatus);
    }

    @Test
    void shouldListOnlyCurrentUserBudgetsWithoutFilters() {
        Page<BudgetResponseDTO> result = findAll(null, null, null);

        assertThat(result.getTotalElements()).isEqualTo(2);
        assertThat(result.getContent())
                .extracting(BudgetResponseDTO::getTitle)
                .containsExactlyInAnyOrder("Reforma cozinha", "Pintura da sala");
    }

    @Test
    void shouldFilterByTitleCaseInsensitive() {
        Page<BudgetResponseDTO> result = findAll("COZINHA", null, null);

        assertThat(result.getContent())
                .extracting(BudgetResponseDTO::getTitle)
                .containsExactly("Reforma cozinha");
    }

    @Test
    void shouldFilterByStatus() {
        Page<BudgetResponseDTO> result = findAll(null, "waiting", null);

        assertThat(result.getContent())
                .extracting(BudgetResponseDTO::getTitle)
                .containsExactly("Reforma cozinha");
    }

    @Test
    void shouldFilterByPaymentStatus() {
        Page<BudgetResponseDTO> result = findAll(null, null, "paid");

        assertThat(result.getContent())
                .extracting(BudgetResponseDTO::getTitle)
                .containsExactly("Pintura da sala");
    }

    @Test
    void shouldCombineAllFilters() {
        assertThat(findAll("pintura", "approved", "paid").getContent())
                .extracting(BudgetResponseDTO::getTitle)
                .containsExactly("Pintura da sala");

        assertThat(findAll("pintura", "waiting", "paid").getTotalElements()).isZero();
        assertThat(findAll("reforma", null, "pending").getTotalElements()).isEqualTo(1);
    }
}
