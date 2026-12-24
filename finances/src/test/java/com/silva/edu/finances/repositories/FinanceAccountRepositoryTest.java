package com.silva.edu.finances.repositories;

import com.silva.edu.finances.domain.entities.CreditCard;
import com.silva.edu.finances.domain.entities.FinanceAccount;
import com.silva.edu.finances.domain.enums.CardStatus;
import com.silva.edu.finances.domain.enums.FinancialAccountType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
class FinanceAccountRepositoryTest {

    @Autowired
    private FinanceAccountRepository accounts;

    @Autowired
    private CreditCardRepository cards;

    @Test
    void countByOwnerIdAndTypeCountsOnlyOwnerAccountsOfThatType() {
        UUID owner1 = UUID.randomUUID();
        UUID owner2 = UUID.randomUUID();
        saveAccount("PF-1", owner1, FinancialAccountType.PF);
        saveAccount("PJ-1", owner1, FinancialAccountType.PJ);
        saveAccount("PJ-2", owner1, FinancialAccountType.PJ);
        saveAccount("PF-2", owner2, FinancialAccountType.PF);
        accounts.flush();

        assertThat(accounts.countByOwnerIdAndType(owner1, FinancialAccountType.PF)).isEqualTo(1);
        assertThat(accounts.countByOwnerIdAndType(owner1, FinancialAccountType.PJ)).isEqualTo(2);
        assertThat(accounts.countByOwnerIdAndType(owner2, FinancialAccountType.PF)).isEqualTo(1);
        assertThat(accounts.countByOwnerIdAndType(owner2, FinancialAccountType.PJ)).isZero();
        assertThat(accounts.countByOwnerIdAndType(UUID.randomUUID(), FinancialAccountType.PF)).isZero();
    }

    @Test
    void findAllByAccountIdAndStatusReturnsOnlyRequestedStatus() {
        UUID owner = UUID.randomUUID();
        saveCard("ACC-1", owner, CardStatus.ACTIVE);
        saveCard("ACC-1", owner, CardStatus.DELETED);
        saveCard("ACC-2", owner, CardStatus.ACTIVE);
        cards.flush();

        assertThat(cards.findAllByAccountIdAndStatus("ACC-1", CardStatus.ACTIVE))
                .hasSize(1)
                .allMatch(card -> card.getStatus() == CardStatus.ACTIVE && card.getAccountId().equals("ACC-1"));
    }

    private void saveAccount(String id, UUID owner, FinancialAccountType type) {
        FinanceAccount account = new FinanceAccount();
        account.setId(id);
        account.setOwnerId(owner);
        account.setName("Conta " + id);
        account.setType(type);
        account.setOpeningBalance(BigDecimal.ZERO);
        account.setCurrency("BRL");
        accounts.save(account);
    }

    private void saveCard(String accountId, UUID owner, CardStatus status) {
        CreditCard card = new CreditCard();
        card.setAccountId(accountId);
        card.setUserId(owner);
        card.setName("Cartão");
        card.setStatus(status);
        cards.save(card);
    }
}
