package com.edu.silva.budgets.domain.entities;

import com.edu.silva.budgets.domain.enums.BudgetStatus;
import org.junit.jupiter.api.Test;

import java.util.Date;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class BudgetTest {

    @Test
    void shouldInitializeItemsAsMutableList() {
        Budget budget = new Budget();

        assertThat(budget.getItems()).isNotNull().isEmpty();

        Item item = new Item();
        item.setName("Item");
        budget.getItems().add(item);

        assertThat(budget.getItems()).containsExactly(item);
    }

    @Test
    void shouldExposeAllFields() {
        UUID id = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID approvalToken = UUID.randomUUID();
        Date date = new Date();
        Client client = new Client();
        client.setId(UUID.randomUUID());

        Budget budget = new Budget();
        budget.setId(id);
        budget.setCreatedDate(date);
        budget.setUpdatedDate(date);
        budget.setTitle("Proposta");
        budget.setDescription("Descrição");
        budget.setTerms("Termos");
        budget.setObservations("Observações");
        budget.setValidate(1);
        budget.setStatus(BudgetStatus.APPROVED);
        budget.setClient(client);
        budget.setUserId(userId);
        budget.setKanbanOrder(2);
        budget.setApprovalToken(approvalToken);

        assertThat(budget.getId()).isEqualTo(id);
        assertThat(budget.getCreatedDate()).isEqualTo(date);
        assertThat(budget.getUpdatedDate()).isEqualTo(date);
        assertThat(budget.getTitle()).isEqualTo("Proposta");
        assertThat(budget.getDescription()).isEqualTo("Descrição");
        assertThat(budget.getTerms()).isEqualTo("Termos");
        assertThat(budget.getObservations()).isEqualTo("Observações");
        assertThat(budget.getValidate()).isEqualTo(1);
        assertThat(budget.getStatus()).isEqualTo(BudgetStatus.APPROVED);
        assertThat(budget.getClient()).isSameAs(client);
        assertThat(budget.getUserId()).isEqualTo(userId);
        assertThat(budget.getKanbanOrder()).isEqualTo(2);
        assertThat(budget.getApprovalToken()).isEqualTo(approvalToken);
    }
}
