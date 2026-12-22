package com.edu.silva.budgets.domain.entities;

import com.edu.silva.budgets.domain.enums.ClientStatus;
import org.junit.jupiter.api.Test;

import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ClientTest {

    @Test
    void shouldCreateClientFromConstructor() {
        Client client = new Client("Cliente", "cliente@example.com", "11999999999", "Observação");

        assertThat(client.getName()).isEqualTo("Cliente");
        assertThat(client.getEmail()).isEqualTo("cliente@example.com");
        assertThat(client.getPhone()).isEqualTo("11999999999");
        assertThat(client.getObservations()).isEqualTo("Observação");
    }

    @Test
    void shouldExposeAllFields() {
        UUID id = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Date date = new Date();
        List<Budget> budgets = List.of(new Budget());

        Client client = new Client();
        client.setId(id);
        client.setCreatedDate(date);
        client.setUpdatedDate(date);
        client.setName("Cliente");
        client.setEmail("cliente@example.com");
        client.setPhone("11999999999");
        client.setStatus(ClientStatus.WORKING);
        client.setObservations("Observação");
        client.setBudgets(budgets);
        client.setUserId(userId);

        assertThat(client.getId()).isEqualTo(id);
        assertThat(client.getCreatedDate()).isEqualTo(date);
        assertThat(client.getUpdatedDate()).isEqualTo(date);
        assertThat(client.getName()).isEqualTo("Cliente");
        assertThat(client.getEmail()).isEqualTo("cliente@example.com");
        assertThat(client.getPhone()).isEqualTo("11999999999");
        assertThat(client.getStatus()).isEqualTo(ClientStatus.WORKING);
        assertThat(client.getObservations()).isEqualTo("Observação");
        assertThat(client.getBudgets()).isEqualTo(budgets);
        assertThat(client.getUserId()).isEqualTo(userId);
    }
}
