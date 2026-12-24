package com.silva.edu.finances.repositories;

import com.silva.edu.finances.domain.entities.Transaction;
import com.silva.edu.finances.domain.enums.TransactionEntryType;
import com.silva.edu.finances.domain.enums.TransactionStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
class TransactionRepositoryTest {

    @Autowired
    private TransactionRepository transactions;

    @Test
    void variableHistoryCountsOnlyNormalConfirmedTransactionsWithoutRecurrenceInRange() {
        UUID userId = UUID.randomUUID();
        String accountId = "ACC-1";
        save(userId, accountId, "100.00", true, "2026-06-10",
                TransactionStatus.OK, TransactionEntryType.NORMAL);
        save(userId, accountId, "40.00", false, "2026-06-11",
                TransactionStatus.OK, TransactionEntryType.NORMAL);
        save(userId, accountId, "60.00", false, "2026-06-12",
                TransactionStatus.OK, TransactionEntryType.CARD);
        save(userId, accountId, "30.00", false, "2026-06-13",
                TransactionStatus.OK, TransactionEntryType.TRANSFER);
        save(userId, accountId, "20.00", false, "2026-06-14",
                TransactionStatus.OK, TransactionEntryType.INVOICE_PAYMENT);
        save(userId, accountId, "99.00", false, "2026-06-15",
                TransactionStatus.PENDING, TransactionEntryType.NORMAL);
        save(userId, accountId, "5.00", false, "2026-05-31",
                TransactionStatus.OK, TransactionEntryType.NORMAL);
        transactions.flush();

        List<Object[]> rows = transactions.sumVariableHistory(userId, accountId,
                toDate(LocalDate.of(2026, 6, 1)), toDate(LocalDate.of(2026, 7, 1)));

        Map<Boolean, Object[]> byIncome = rows.stream()
                .collect(Collectors.toMap(row -> (Boolean) row[0], Function.identity()));
        assertThat(byIncome).containsOnlyKeys(true, false);
        assertThat((BigDecimal) byIncome.get(true)[1]).isEqualByComparingTo("100");
        assertThat(((Number) byIncome.get(true)[2]).longValue()).isEqualTo(1);
        assertThat((BigDecimal) byIncome.get(false)[1]).isEqualByComparingTo("40");
        assertThat(((Number) byIncome.get(false)[2]).longValue()).isEqualTo(1);
    }

    @Test
    void findByIdIncludingDeletedFindsSoftDeletedTransaction() {
        UUID userId = UUID.randomUUID();
        Transaction transaction = save(userId, "ACC-1", "25.00", false, "2026-06-10",
                TransactionStatus.REVIEW, TransactionEntryType.NORMAL);
        transactions.flush();

        transactions.delete(transaction);
        transactions.flush();

        assertThat(transactions.findById(transaction.getId())).isEmpty();
        Transaction deleted = transactions.findByIdIncludingDeleted(transaction.getId()).orElseThrow();
        assertThat(deleted.getId()).isEqualTo(transaction.getId());
        assertThat(deleted.getUserId()).isEqualTo(userId);
        assertThat(deleted.getAccountId()).isEqualTo("ACC-1");
        assertThat(deleted.getStatus()).isEqualTo(TransactionStatus.DELETED);
    }

    private Transaction save(UUID userId, String accountId, String value, boolean income, String date,
                             TransactionStatus status, TransactionEntryType entryType) {
        Transaction transaction = new Transaction();
        transaction.setUserId(userId);
        transaction.setAccountId(accountId);
        transaction.setTitle("Lançamento");
        transaction.setValue(new BigDecimal(value));
        transaction.setIncome(income);
        transaction.setExecutionDate(toDate(LocalDate.parse(date)));
        transaction.setStatus(status);
        transaction.setEntryType(entryType);
        return transactions.save(transaction);
    }

    private Date toDate(LocalDate date) {
        return Date.from(date.atTime(12, 0).toInstant(ZoneOffset.UTC));
    }
}
