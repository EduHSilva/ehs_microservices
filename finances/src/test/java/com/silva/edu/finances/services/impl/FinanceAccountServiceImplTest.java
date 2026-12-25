package com.silva.edu.finances.services.impl;

import com.silva.edu.finances.domain.dtos.request.CreateFinanceAccountRequest;
import com.silva.edu.finances.domain.dtos.request.UpdateFinanceAccountRequest;
import com.silva.edu.finances.domain.dtos.response.FinanceAccountResponse;
import com.silva.edu.finances.domain.entities.FinanceAccount;
import com.silva.edu.finances.domain.entities.FinanceAccountMember;
import com.silva.edu.finances.domain.entities.Recurrence;
import com.silva.edu.finances.domain.entities.Transaction;
import com.silva.edu.finances.domain.enums.AccountMemberStatus;
import com.silva.edu.finances.domain.enums.FinancialAccountType;
import com.silva.edu.finances.infra.config.UserContext;
import com.silva.edu.finances.infra.exceptions.CustomExceptions;
import com.silva.edu.finances.infra.plan.FinancesPlanGate;
import com.silva.edu.finances.repositories.FinanceAccountMemberRepository;
import com.silva.edu.finances.repositories.FinanceAccountRepository;
import com.silva.edu.finances.repositories.RecurrenceRepository;
import com.silva.edu.finances.repositories.TransactionRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FinanceAccountServiceImplTest {

    @Mock
    private FinanceAccountRepository accounts;

    @Mock
    private FinanceAccountMemberRepository members;

    @Mock
    private TransactionRepository transactions;

    @Mock
    private RecurrenceRepository recurrences;

    @Mock
    private FinancesPlanGate planGate;

    @InjectMocks
    private FinanceAccountServiceImpl service;

    private final UUID userId = UUID.randomUUID();

    @AfterEach
    void clearUser() {
        UserContext.clear();
    }

    private FinanceAccount account(String id, UUID owner, String name) {
        FinanceAccount account = new FinanceAccount();
        account.setId(id);
        account.setOwnerId(owner);
        account.setName(name);
        account.setType(FinancialAccountType.PF);
        account.setOpeningBalance(BigDecimal.valueOf(100));
        account.setCurrency("BRL");
        account.setLegacyDataMigrated(true);
        return account;
    }

    private FinanceAccountMember membership(String accountId, UUID memberUser) {
        FinanceAccountMember member = new FinanceAccountMember();
        member.setAccountId(accountId);
        member.setUserId(memberUser);
        member.setStatus(AccountMemberStatus.ACTIVE);
        return member;
    }

    @Test
    void listMineIncludesOwnedAndSharedAccountsWithRoles() {
        UserContext.setUser(userId);
        String personalId = "PF-" + userId;
        FinanceAccount personal = account(personalId, userId, "Conta pessoal");
        FinanceAccount owned = account("ACC-OWNED", userId, "Negócio");
        FinanceAccount shared = account("ACC-SHARED", UUID.randomUUID(), "Casa");

        when(accounts.findByIdAndOwnerId(personalId, userId)).thenReturn(Optional.of(personal));
        when(accounts.findAllByOwnerId(userId)).thenReturn(List.of(personal, owned));
        FinanceAccountMember sharedMember = membership("ACC-SHARED", userId);
        FinanceAccountMember ownMember = membership("ACC-OWNED", userId);
        when(members.findAllByUserIdAndStatus(userId, AccountMemberStatus.ACTIVE))
                .thenReturn(List.of(sharedMember, ownMember));
        when(accounts.findById("ACC-SHARED")).thenReturn(Optional.of(shared));
        when(accounts.findById("ACC-OWNED")).thenReturn(Optional.of(owned));
        when(transactions.sumNetByAccountAndUser(eq(personalId), eq(userId), any(Date.class)))
                .thenReturn(BigDecimal.valueOf(50));
        when(transactions.sumNetByAccountAndUser(eq("ACC-OWNED"), eq(userId), any(Date.class)))
                .thenReturn(null);
        when(transactions.sumNetByAccountAndUser(eq("ACC-SHARED"), eq(shared.getOwnerId()), any(Date.class)))
                .thenReturn(BigDecimal.valueOf(20));

        List<FinanceAccountResponse> result = service.listMine();

        assertThat(result).extracting(FinanceAccountResponse::id)
                .containsExactly(personalId, "ACC-OWNED", "ACC-SHARED");
        assertThat(result).extracting(FinanceAccountResponse::role)
                .containsExactly("OWNER", "OWNER", "MEMBER");
        assertThat(result.get(0).balance()).isEqualByComparingTo(BigDecimal.valueOf(150));
        assertThat(result.get(1).balance()).isEqualByComparingTo(BigDecimal.valueOf(100));
        assertThat(result.get(2).balance()).isEqualByComparingTo(BigDecimal.valueOf(120));
        verify(transactions, never()).assignLegacyTransactions(any(), any());
    }

    @Test
    void createChecksOwnerAccountsCountByTypeAndPropagatesPlanLimitExceeded() {
        UserContext.setUser(userId);
        when(accounts.countByOwnerIdAndType(userId, FinancialAccountType.PJ)).thenReturn(1L);
        doThrow(new CustomExceptions.PlanLimitExceededException(
                FinancesPlanGate.LIMIT_ACCOUNTS_PJ, 1, 1L, "blocked"))
                .when(planGate).requireAccountCreation(userId, FinancialAccountType.PJ, 1L);

        assertThatThrownBy(() -> service.create(new CreateFinanceAccountRequest(
                "Empresa", FinancialAccountType.PJ, BigDecimal.ZERO)))
                .isInstanceOf(CustomExceptions.PlanLimitExceededException.class)
                .hasMessage("blocked");

        verify(accounts).countByOwnerIdAndType(userId, FinancialAccountType.PJ);
        verify(planGate).requireAccountCreation(userId, FinancialAccountType.PJ, 1L);
        verify(accounts, never()).save(any());
        verifyNoInteractions(transactions);
    }

    @Test
    void createAllowsWhenCurrentOwnedAccountsBelowLimit() {
        UserContext.setUser(userId);
        when(accounts.countByOwnerIdAndType(userId, FinancialAccountType.PF)).thenReturn(0L);
        when(accounts.save(any(FinanceAccount.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(transactions.sumNetByAccountAndUser(anyString(), eq(userId), any(Date.class))).thenReturn(null);

        service.create(new CreateFinanceAccountRequest("Pessoal", FinancialAccountType.PF, BigDecimal.ZERO));

        verify(planGate).requireAccountCreation(userId, FinancialAccountType.PF, 0L);
        verify(accounts).save(any(FinanceAccount.class));
    }

    @Test
    void createTrimsNameUsesBrlAndOwnerRole() {
        UserContext.setUser(userId);
        when(accounts.save(any(FinanceAccount.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(transactions.sumNetByAccountAndUser(anyString(), eq(userId), any(Date.class))).thenReturn(null);

        FinanceAccountResponse response = service.create(new CreateFinanceAccountRequest(
                "  Minha conta  ", FinancialAccountType.PJ, BigDecimal.valueOf(250)));

        ArgumentCaptor<FinanceAccount> captor = ArgumentCaptor.forClass(FinanceAccount.class);
        verify(accounts).save(captor.capture());
        FinanceAccount saved = captor.getValue();
        assertThat(saved.getId()).isNotBlank();
        assertThat(saved.getOwnerId()).isEqualTo(userId);
        assertThat(saved.getName()).isEqualTo("Minha conta");
        assertThat(saved.getType()).isEqualTo(FinancialAccountType.PJ);
        assertThat(saved.getOpeningBalance()).isEqualByComparingTo(BigDecimal.valueOf(250));
        assertThat(saved.getCurrency()).isEqualTo("BRL");

        assertThat(response.role()).isEqualTo("OWNER");
        assertThat(response.currency()).isEqualTo("BRL");
        assertThat(response.balance()).isEqualByComparingTo(BigDecimal.valueOf(250));
    }

    @Test
    void updateTrimsNameAndChangesOpeningBalance() {
        UserContext.setUser(userId);
        FinanceAccount owned = account("ACC-1", userId, "Antiga");
        when(accounts.findById("ACC-1")).thenReturn(Optional.of(owned));
        when(accounts.save(owned)).thenReturn(owned);
        when(transactions.sumNetByAccountAndUser(eq("ACC-1"), eq(userId), any(Date.class)))
                .thenReturn(BigDecimal.valueOf(10));

        FinanceAccountResponse response = service.update("ACC-1",
                new UpdateFinanceAccountRequest("  Nova  ", BigDecimal.valueOf(500)));

        assertThat(owned.getName()).isEqualTo("Nova");
        assertThat(owned.getOpeningBalance()).isEqualByComparingTo(BigDecimal.valueOf(500));
        assertThat(response.name()).isEqualTo("Nova");
        assertThat(response.balance()).isEqualByComparingTo(BigDecimal.valueOf(510));
        verify(accounts).save(owned);
        verifyNoInteractions(planGate);
    }

    @Test
    void updateKeepsOpeningBalanceWhenNull() {
        UserContext.setUser(userId);
        FinanceAccount owned = account("ACC-1", userId, "Antiga");
        when(accounts.findById("ACC-1")).thenReturn(Optional.of(owned));
        when(accounts.save(owned)).thenReturn(owned);
        when(transactions.sumNetByAccountAndUser(eq("ACC-1"), eq(userId), any(Date.class))).thenReturn(null);

        service.update("ACC-1", new UpdateFinanceAccountRequest("Nova", null));

        assertThat(owned.getOpeningBalance()).isEqualByComparingTo(BigDecimal.valueOf(100));
        assertThat(owned.getName()).isEqualTo("Nova");
    }

    @Test
    void updateRejectsNonOwnerEvenWhenMemberHasAccess() {
        UserContext.setUser(userId);
        FinanceAccount shared = account("ACC-1", UUID.randomUUID(), "Casa");
        when(accounts.findById("ACC-1")).thenReturn(Optional.of(shared));
        when(members.existsByAccountIdAndUserIdAndStatus("ACC-1", userId, AccountMemberStatus.ACTIVE)).thenReturn(true);

        assertThatThrownBy(() -> service.update("ACC-1",
                new UpdateFinanceAccountRequest("Tentativa", null)))
                .isInstanceOf(CustomExceptions.ForbiddenException.class)
                .hasMessage("Only the account owner can edit the account");

        verify(accounts, never()).save(any());
    }

    @Test
    void getReturnsOwnerRole() {
        UserContext.setUser(userId);
        FinanceAccount owned = account("ACC-1", userId, "Minha");
        when(accounts.findById("ACC-1")).thenReturn(Optional.of(owned));
        when(transactions.sumNetByAccountAndUser(eq("ACC-1"), eq(userId), any(Date.class)))
                .thenReturn(BigDecimal.valueOf(5));

        FinanceAccountResponse response = service.get("ACC-1");

        assertThat(response.role()).isEqualTo("OWNER");
        assertThat(response.balance()).isEqualByComparingTo(BigDecimal.valueOf(105));
    }

    @Test
    void getReturnsMemberRole() {
        UserContext.setUser(userId);
        UUID owner = UUID.randomUUID();
        FinanceAccount shared = account("ACC-1", owner, "Casa");
        when(accounts.findById("ACC-1")).thenReturn(Optional.of(shared));
        when(members.existsByAccountIdAndUserIdAndStatus("ACC-1", userId, AccountMemberStatus.ACTIVE)).thenReturn(true);
        when(transactions.sumNetByAccountAndUser(eq("ACC-1"), eq(owner), any(Date.class))).thenReturn(null);

        FinanceAccountResponse response = service.get("ACC-1");

        assertThat(response.role()).isEqualTo("MEMBER");
        assertThat(response.balance()).isEqualByComparingTo(BigDecimal.valueOf(100));
    }

    @Test
    void requireAccountRejectsNullOrBlankId() {
        UserContext.setUser(userId);

        assertThatThrownBy(() -> service.requireAccount(null))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("FinanceAccount não encontrado: null");
        assertThatThrownBy(() -> service.requireAccount("  "))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class);
        verify(accounts, never()).findById(anyString());
    }

    @Test
    void requireAccountRejectsUnknownOrUnauthorizedAccount() {
        UserContext.setUser(userId);
        when(accounts.findById("missing")).thenReturn(Optional.empty());
        FinanceAccount other = account("ACC-OTHER", UUID.randomUUID(), "Outra");
        when(accounts.findById("ACC-OTHER")).thenReturn(Optional.of(other));
        when(members.existsByAccountIdAndUserIdAndStatus("ACC-OTHER", userId, AccountMemberStatus.ACTIVE))
                .thenReturn(false);

        assertThatThrownBy(() -> service.requireAccount("missing"))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("FinanceAccount não encontrado: missing");
        assertThatThrownBy(() -> service.requireAccount("ACC-OTHER"))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("FinanceAccount não encontrado: ACC-OTHER");
    }

    @Test
    void requireAccessAcceptsMemberAndOwnerOf() {
        UserContext.setUser(userId);
        UUID owner = UUID.randomUUID();
        FinanceAccount shared = account("ACC-1", owner, "Casa");
        when(accounts.findById("ACC-1")).thenReturn(Optional.of(shared));
        when(members.existsByAccountIdAndUserIdAndStatus("ACC-1", userId, AccountMemberStatus.ACTIVE)).thenReturn(true);

        service.requireAccess("ACC-1");
        UUID result = service.ownerOf("ACC-1");

        assertThat(result).isEqualTo(owner);
    }

    @Test
    void accessibleAccountIdsDeduplicatesOwnedAndMemberAccounts() {
        UserContext.setUser(userId);
        String personalId = "PF-" + userId;
        FinanceAccount a = account("ACC-A", userId, "A");
        FinanceAccount b = account("ACC-B", userId, "B");
        when(accounts.findAllByOwnerId(userId)).thenReturn(List.of(a, b));
        when(members.findAllByUserIdAndStatus(userId, AccountMemberStatus.ACTIVE))
                .thenReturn(List.of(membership("ACC-B", userId), membership("ACC-C", userId)));

        List<String> ids = service.accessibleAccountIds();

        assertThat(ids).containsExactly("ACC-A", "ACC-B", "ACC-C");
        assertThat(ids).doesNotContain(personalId);
    }

    @Test
    void visibleUserIdsIncludesCallerOwnersAndActiveMembers() {
        UserContext.setUser(userId);
        UUID sharedOwner = UUID.randomUUID();
        UUID memberUserId = UUID.randomUUID();
        String personalId = "PF-" + userId;
        FinanceAccount owned = account(personalId, userId, "Pessoal");
        FinanceAccount shared = account("ACC-SHARED", sharedOwner, "Casa");
        when(members.findAllByUserIdAndStatus(userId, AccountMemberStatus.ACTIVE))
                .thenReturn(List.of(membership("ACC-SHARED", userId)));
        when(accounts.findById("ACC-SHARED")).thenReturn(Optional.of(shared));
        when(accounts.findAllByOwnerId(userId)).thenReturn(List.of(owned));
        when(members.findAllByAccountIdInAndStatus(List.of(personalId), AccountMemberStatus.ACTIVE))
                .thenReturn(List.of(membership(personalId, memberUserId), membership(personalId, null)));

        Set<UUID> visible = service.visibleUserIds();

        assertThat(visible).containsExactlyInAnyOrder(userId, sharedOwner, memberUserId);
    }

    @Test
    void visibleUserIdsSkipsOwnedMembershipQueryWhenUserOwnsNoAccounts() {
        UserContext.setUser(userId);
        when(members.findAllByUserIdAndStatus(userId, AccountMemberStatus.ACTIVE)).thenReturn(List.of());
        when(accounts.findAllByOwnerId(userId)).thenReturn(List.of());

        Set<UUID> visible = service.visibleUserIds();

        assertThat(visible).containsExactly(userId);
        verify(members, never()).findAllByAccountIdInAndStatus(any(), any());
    }

    @Test
    void getOrCreatePersonalDefaultCreatesAccountAndMigratesLegacyData() {
        UserContext.setUser(userId);
        String personalId = "PF-" + userId;
        when(accounts.findByIdAndOwnerId(personalId, userId)).thenReturn(Optional.empty());
        when(accounts.findById(personalId)).thenReturn(Optional.empty());
        when(accounts.save(any(FinanceAccount.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Transaction legacy = new Transaction();
        legacy.setIncome(false);
        Recurrence recurrence = new Recurrence();
        recurrence.setIncome(true);
        legacy.setRecurrence(recurrence);

        when(transactions.findAllByUserIdAndRecurrenceIsNotNull(eq(userId), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(legacy), PageRequest.of(0, 500), 1));

        String result = service.getOrCreatePersonalDefault();

        assertThat(result).isEqualTo(personalId);
        ArgumentCaptor<FinanceAccount> accountCaptor = ArgumentCaptor.forClass(FinanceAccount.class);
        verify(accounts, times(2)).save(accountCaptor.capture());
        FinanceAccount created = accountCaptor.getAllValues().get(0);
        assertThat(created.getId()).isEqualTo(personalId);
        assertThat(created.getOwnerId()).isEqualTo(userId);
        assertThat(created.getName()).isEqualTo("Conta pessoal");
        assertThat(created.getType()).isEqualTo(FinancialAccountType.PF);
        assertThat(created.getOpeningBalance()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(created.getCurrency()).isEqualTo("BRL");
        assertThat(created.isLegacyDataMigrated()).isTrue();
        verify(transactions).assignLegacyTransactions(userId, personalId);
        verify(recurrences).assignLegacyRecurrences(userId, personalId);
        assertThat(legacy.isIncome()).isTrue();
        verify(transactions).saveAll(List.of(legacy));
    }

    @Test
    void getOrCreatePersonalDefaultReturnsExistingMigratedAccount() {
        UserContext.setUser(userId);
        String personalId = "PF-" + userId;
        FinanceAccount existing = account(personalId, userId, "Conta pessoal");
        when(accounts.findByIdAndOwnerId(personalId, userId)).thenReturn(Optional.of(existing));

        String result = service.getOrCreatePersonalDefault();

        assertThat(result).isEqualTo(personalId);
        verify(accounts, never()).save(any());
        verify(transactions, never()).assignLegacyTransactions(any(), any());
        verify(transactions, never()).findAllByUserIdAndRecurrenceIsNotNull(any(), any());
    }

    @Test
    void getOrCreatePersonalDefaultRejectsAccountOwnedByAnotherUser() {
        UserContext.setUser(userId);
        String personalId = "PF-" + userId;
        FinanceAccount foreign = account(personalId, UUID.randomUUID(), "Conta pessoal");
        when(accounts.findByIdAndOwnerId(personalId, userId)).thenReturn(Optional.empty());
        when(accounts.findById(personalId)).thenReturn(Optional.of(foreign));

        assertThatThrownBy(() -> service.getOrCreatePersonalDefault())
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("FinanceAccount não encontrado: " + personalId);

        verify(accounts, never()).save(any());
    }

    @Test
    void legacyMigrationProcessesMultiplePages() {
        UserContext.setUser(userId);
        String personalId = "PF-" + userId;
        FinanceAccount existing = account(personalId, userId, "Conta pessoal");
        existing.setLegacyDataMigrated(false);
        when(accounts.findByIdAndOwnerId(personalId, userId)).thenReturn(Optional.of(existing));
        when(accounts.save(existing)).thenReturn(existing);

        Recurrence expenseRecurrence = new Recurrence();
        expenseRecurrence.setIncome(false);
        Transaction first = new Transaction();
        first.setIncome(true);
        first.setRecurrence(expenseRecurrence);
        Recurrence incomeRecurrence = new Recurrence();
        incomeRecurrence.setIncome(true);
        Transaction second = new Transaction();
        second.setIncome(false);
        second.setRecurrence(incomeRecurrence);

        when(transactions.findAllByUserIdAndRecurrenceIsNotNull(eq(userId), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(first), PageRequest.of(0, 500), 501))
                .thenReturn(new PageImpl<>(List.of(second), PageRequest.of(1, 500), 501));

        service.getOrCreatePersonalDefault();

        ArgumentCaptor<Pageable> pageCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(transactions, times(2)).findAllByUserIdAndRecurrenceIsNotNull(eq(userId), pageCaptor.capture());
        List<Integer> pages = new ArrayList<>();
        pageCaptor.getAllValues().forEach(pageable -> pages.add(pageable.getPageNumber()));
        assertThat(pages).containsExactly(0, 1);
        assertThat(first.isIncome()).isFalse();
        assertThat(second.isIncome()).isTrue();
        verify(transactions, times(2)).saveAll(any());
        assertThat(existing.isLegacyDataMigrated()).isTrue();
        verify(accounts).save(existing);
    }

    @Test
    void responseUsesEndOfTodayAsCutoff() {
        UserContext.setUser(userId);
        FinanceAccount owned = account("ACC-1", userId, "Minha");
        when(accounts.findById("ACC-1")).thenReturn(Optional.of(owned));
        when(transactions.sumNetByAccountAndUser(eq("ACC-1"), eq(userId), any(Date.class)))
                .thenReturn(BigDecimal.ONE);

        service.get("ACC-1");

        ArgumentCaptor<Date> dateCaptor = ArgumentCaptor.forClass(Date.class);
        verify(transactions).sumNetByAccountAndUser(eq("ACC-1"), eq(userId), dateCaptor.capture());
        Date expected = Date.from(LocalDate.now(ZoneOffset.UTC).plusDays(1)
                .atStartOfDay(ZoneOffset.UTC).toInstant());
        assertThat(dateCaptor.getValue()).isEqualTo(expected);
    }
}
