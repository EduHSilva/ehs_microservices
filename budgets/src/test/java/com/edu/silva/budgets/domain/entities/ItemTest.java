package com.edu.silva.budgets.domain.entities;

import com.edu.silva.common.enums.Status;
import org.junit.jupiter.api.Test;

import java.util.Date;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ItemTest {

    @Test
    void shouldExposeAllFields() {
        UUID id = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Date date = new Date();
        Budget budget = new Budget();

        Item item = new Item();
        item.setId(id);
        item.setCreatedDate(date);
        item.setUpdatedDate(date);
        item.setName("Item");
        item.setDescription("Descrição");
        item.setQuantity(2);
        item.setPriceUn(10.5);
        item.setStatus(Status.ACTIVE);
        item.setUserId(userId);
        item.setBudget(budget);

        assertThat(item.getId()).isEqualTo(id);
        assertThat(item.getCreatedDate()).isEqualTo(date);
        assertThat(item.getUpdatedDate()).isEqualTo(date);
        assertThat(item.getName()).isEqualTo("Item");
        assertThat(item.getDescription()).isEqualTo("Descrição");
        assertThat(item.getQuantity()).isEqualTo(2);
        assertThat(item.getPriceUn()).isEqualTo(10.5);
        assertThat(item.getStatus()).isEqualTo(Status.ACTIVE);
        assertThat(item.getUserId()).isEqualTo(userId);
        assertThat(item.getBudget()).isSameAs(budget);
    }
}
