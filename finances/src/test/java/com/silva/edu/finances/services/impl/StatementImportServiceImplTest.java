package com.silva.edu.finances.services.impl;

import com.silva.edu.finances.domain.dtos.request.StatementImportLineRequest;
import com.silva.edu.finances.domain.dtos.request.StatementImportRequest;
import com.silva.edu.finances.domain.entities.Category;
import com.silva.edu.finances.infra.exceptions.CustomExceptions;
import com.silva.edu.finances.repositories.TransactionImportAuditRepository;
import com.silva.edu.finances.repositories.TransactionRepository;
import com.silva.edu.finances.services.CategoryService;
import com.silva.edu.finances.services.FinanceAccountService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StatementImportServiceImplTest {

    @Mock private TransactionRepository transactions;
    @Mock private CategoryService categories;
    @Mock private FinanceAccountService accountService;
    @Mock private TransactionImportAuditRepository auditRepository;
    @InjectMocks private StatementImportServiceImpl service;

    @Test
    void shouldRejectCategoryWithDirectionDifferentFromImportLine() {
        String accountId = "ACC-1";
        UUID owner = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        when(accountService.ownerOf(accountId)).thenReturn(owner);
        when(transactions.importKeyExists(any(), any(), any())).thenReturn(false);
        when(transactions.findDeletedByImportKey(any(), any(), any())).thenReturn(Optional.empty());
        Category expenseCategory = new Category();
        expenseCategory.setId(categoryId);
        expenseCategory.setIncome(false);
        when(categories.requireAccessible(categoryId)).thenReturn(expenseCategory);

        StatementImportRequest request = new StatementImportRequest(accountId, "bank",
                List.of(new StatementImportLineRequest("Salary", BigDecimal.TEN, true,
                        LocalDate.of(2026, 11, 10), categoryId, null)));

        assertThatThrownBy(() -> service.confirm(request))
                .isInstanceOf(IllegalArgumentException.class);
        verify(transactions, never()).save(any());
    }
}
