package com.edu.silva.budgets.domain.dtos.responses;

import com.edu.silva.budgets.domain.entities.Budget;
import com.edu.silva.budgets.domain.entities.Client;
import com.edu.silva.budgets.domain.entities.Item;
import com.edu.silva.budgets.domain.enums.BudgetStatus;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class BudgetResponseDTOTest {

    @Test
    void shouldMapBudgetWithItemsWithoutConcurrentModification() {
        Client client = new Client();
        client.setId(UUID.randomUUID());
        client.setName("Cliente");

        Item item1 = new Item();
        item1.setName("Item 1");
        item1.setQuantity(2);
        item1.setPriceUn(10.0);
        Item item2 = new Item();
        item2.setName("Item 2");
        item2.setQuantity(1);
        item2.setPriceUn(5.5);

        Budget budget = new Budget();
        budget.setId(UUID.randomUUID());
        budget.setTitle("Proposta");
        budget.setStatus(BudgetStatus.DRAFT);
        budget.setValidate(1);
        budget.setClient(client);
        budget.getItems().add(item1);
        budget.getItems().add(item2);

        BudgetResponseDTO dto = new BudgetResponseDTO(budget);

        assertThat(dto.getId()).isEqualTo(budget.getId());
        assertThat(dto.getTitle()).isEqualTo("Proposta");
        assertThat(dto.getStatus()).isEqualTo(BudgetStatus.DRAFT);
        assertThat(dto.getClientName()).isEqualTo("Cliente");
        assertThat(dto.getClient()).isEqualTo(client.getId().toString());
        assertThat(dto.getItems()).hasSize(2);
        assertThat(dto.getTotal()).isEqualTo(25.5);
    }

    @Test
    void shouldHandleBudgetWithoutClientOrItems() {
        Budget budget = new Budget();
        budget.setTitle("Sem cliente");
        budget.setItems(null);

        BudgetResponseDTO dto = new BudgetResponseDTO(budget);

        assertThat(dto.getClientName()).isNull();
        assertThat(dto.getClient()).isNull();
        assertThat(dto.getItems()).isEmpty();
        assertThat(dto.getTotal()).isZero();
    }
}
