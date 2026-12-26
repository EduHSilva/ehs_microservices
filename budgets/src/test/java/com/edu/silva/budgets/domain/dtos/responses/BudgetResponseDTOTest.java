package com.edu.silva.budgets.domain.dtos.responses;

import com.edu.silva.budgets.domain.entities.Budget;
import com.edu.silva.budgets.domain.entities.Client;
import com.edu.silva.budgets.domain.entities.Item;
import com.edu.silva.budgets.domain.enums.BudgetStatus;
import com.edu.silva.budgets.domain.enums.FinanceSyncStatus;
import com.edu.silva.budgets.domain.enums.PaymentStatus;
import org.junit.jupiter.api.Test;

import java.time.Instant;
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
        Instant paidAt = Instant.parse("2026-01-10T12:00:00Z");
        Instant approvalExpiresAt = Instant.parse("2026-01-15T12:00:00Z");
        budget.setApprovalTokenExpiresAt(approvalExpiresAt);
        budget.setPaymentStatus(PaymentStatus.PAID);
        budget.setPaymentUrl("https://checkout.stripe.com/c/pay/plink_123");
        budget.setPaymentLinkId("plink_123");
        budget.setPaymentAmountCents(2655L);
        budget.setPaymentBaseAmountCents(2550L);
        budget.setPaymentFeeAmountCents(105L);
        budget.setPaidAt(paidAt);
        UUID financeTransactionId = UUID.randomUUID();
        Instant financeSyncedAt = Instant.parse("2026-01-10T12:05:00Z");
        budget.setFinanceSyncStatus(FinanceSyncStatus.SYNCED);
        budget.setFinanceTransactionId(financeTransactionId);
        budget.setFinanceSyncedAt(financeSyncedAt);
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
        assertThat(dto.getPaymentStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(dto.getPaymentUrl()).isEqualTo("https://checkout.stripe.com/c/pay/plink_123");
        assertThat(dto.getPaymentLinkId()).isEqualTo("plink_123");
        assertThat(dto.getPaidAt()).isEqualTo(paidAt);
        assertThat(dto.getPaymentAmountCents()).isEqualTo(2655L);
        assertThat(dto.getPaymentBaseAmountCents()).isEqualTo(2550L);
        assertThat(dto.getPaymentFeeAmountCents()).isEqualTo(105L);
        assertThat(dto.getFinanceSyncStatus()).isEqualTo(FinanceSyncStatus.SYNCED);
        assertThat(dto.getFinanceTransactionId()).isEqualTo(financeTransactionId);
        assertThat(dto.getFinanceSyncedAt()).isEqualTo(financeSyncedAt);
        assertThat(dto.getApprovalTokenExpiresAt()).isEqualTo(approvalExpiresAt);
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
        assertThat(dto.getPaymentStatus()).isEqualTo(PaymentStatus.NONE);
        assertThat(dto.getPaymentUrl()).isNull();
        assertThat(dto.getPaymentLinkId()).isNull();
        assertThat(dto.getPaidAt()).isNull();
        assertThat(dto.getPaymentAmountCents()).isNull();
        assertThat(dto.getPaymentBaseAmountCents()).isNull();
        assertThat(dto.getPaymentFeeAmountCents()).isZero();
        assertThat(dto.getFinanceSyncStatus()).isEqualTo(FinanceSyncStatus.NONE);
        assertThat(dto.getFinanceTransactionId()).isNull();
        assertThat(dto.getFinanceSyncedAt()).isNull();
        assertThat(dto.getFinanceSyncError()).isNull();
    }
}
