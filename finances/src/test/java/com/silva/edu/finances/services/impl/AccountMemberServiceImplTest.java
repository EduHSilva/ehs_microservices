package com.silva.edu.finances.services.impl;

import com.silva.edu.finances.domain.dtos.request.AccountInviteActionRequest;
import com.silva.edu.finances.domain.dtos.request.InviteAccountMemberRequest;
import com.silva.edu.finances.domain.dtos.response.AccountMemberResponse;
import com.silva.edu.finances.domain.dtos.response.AccountMembersResponse;
import com.silva.edu.finances.domain.dtos.response.IncomingAccountInviteResponse;
import com.silva.edu.finances.domain.entities.FinanceAccount;
import com.silva.edu.finances.domain.entities.FinanceAccountMember;
import com.silva.edu.finances.domain.enums.AccountMemberStatus;
import com.silva.edu.finances.infra.config.UserContext;
import com.silva.edu.finances.infra.exceptions.CustomExceptions;
import com.silva.edu.finances.infra.integration.AccountInviteNotifier;
import com.silva.edu.finances.infra.integration.UsersServiceClient;
import com.silva.edu.finances.infra.plan.FinancesPlanGate;
import com.silva.edu.finances.repositories.FinanceAccountMemberRepository;
import com.silva.edu.finances.repositories.FinanceAccountRepository;
import com.silva.edu.finances.services.FinanceAccountService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountMemberServiceImplTest {

    @Mock
    private FinanceAccountService accounts;

    @Mock
    private FinanceAccountRepository accountRepository;

    @Mock
    private FinanceAccountMemberRepository members;

    @Mock
    private UsersServiceClient users;

    @Mock
    private AccountInviteNotifier notifier;

    @Mock
    private FinancesPlanGate planGate;

    private AccountMemberServiceImpl service;

    private final UUID userId = UUID.randomUUID();
    private final String accountId = "ACC-1";

    @BeforeEach
    void setUp() {
        service = new AccountMemberServiceImpl(accounts, accountRepository, members, users, notifier, planGate, 24);
    }

    @AfterEach
    void clearUser() {
        UserContext.clear();
    }

    private FinanceAccount account(UUID owner, String name) {
        FinanceAccount account = new FinanceAccount();
        account.setId(accountId);
        account.setOwnerId(owner);
        account.setName(name);
        return account;
    }

    private FinanceAccountMember member(UUID id, String email, AccountMemberStatus status) {
        FinanceAccountMember member = new FinanceAccountMember();
        member.setId(id);
        member.setAccountId(accountId);
        member.setEmail(email);
        member.setStatus(status);
        member.setToken("old-token");
        return member;
    }

    private UsersServiceClient.Profile profile(UUID id, String username, String email) {
        return new UsersServiceClient.Profile(id.toString(), username, email);
    }

    @Test
    void listShowsTokenOnlyForPendingInvitesWhenCallerIsOwner() {
        UserContext.setUser(userId);
        FinanceAccount account = account(userId, "Casa");
        when(accounts.requireAccount(accountId)).thenReturn(account);
        when(users.findById(userId)).thenReturn(Optional.of(profile(userId, "Dono", "dono@example.com")));

        FinanceAccountMember pending = member(UUID.randomUUID(), "pendente@example.com", AccountMemberStatus.PENDING);
        pending.setToken("pending-token");
        FinanceAccountMember active = member(UUID.randomUUID(), "ativo@example.com", AccountMemberStatus.ACTIVE);
        active.setToken("active-token");
        when(members.findAllByAccountIdAndStatusInOrderByCreatedAtAsc(accountId,
                List.of(AccountMemberStatus.PENDING, AccountMemberStatus.ACTIVE))).thenReturn(List.of(pending, active));

        AccountMembersResponse response = service.list(accountId);

        assertThat(response.accountName()).isEqualTo("Casa");
        assertThat(response.ownerName()).isEqualTo("Dono");
        assertThat(response.ownerEmail()).isEqualTo("dono@example.com");
        assertThat(response.members()).hasSize(2);
        assertThat(response.members().get(0).token()).isEqualTo("pending-token");
        assertThat(response.members().get(1).token()).isNull();
    }

    @Test
    void listRejectsNonOwnerEvenWhenActiveMember() {
        UUID owner = UUID.randomUUID();
        UserContext.setUser(userId);
        when(accounts.requireAccount(accountId)).thenReturn(account(owner, "Casa"));

        assertThatThrownBy(() -> service.list(accountId))
                .isInstanceOf(CustomExceptions.ForbiddenException.class)
                .hasMessage("Only the account owner can manage members");

        verifyNoInteractions(members, users, notifier, planGate);
    }

    @Test
    void listToleratesMissingOwnerProfileForOwner() {
        UserContext.setUser(userId);
        when(accounts.requireAccount(accountId)).thenReturn(account(userId, "Casa"));
        when(users.findById(userId)).thenReturn(Optional.empty());
        FinanceAccountMember pending = member(UUID.randomUUID(), "pendente@example.com", AccountMemberStatus.PENDING);
        pending.setToken("pending-token");
        when(members.findAllByAccountIdAndStatusInOrderByCreatedAtAsc(accountId,
                List.of(AccountMemberStatus.PENDING, AccountMemberStatus.ACTIVE))).thenReturn(List.of(pending));

        AccountMembersResponse response = service.list(accountId);

        assertThat(response.ownerName()).isNull();
        assertThat(response.ownerEmail()).isNull();
        assertThat(response.members().get(0).token()).isEqualTo("pending-token");
    }

    @Test
    void inviteChecksOwnerPlanAndPropagatesPlanLimitExceeded() {
        UUID owner = UUID.randomUUID();
        UserContext.setUser(owner);
        when(accounts.requireAccount(accountId)).thenReturn(account(owner, "Casa"));
        doThrow(new CustomExceptions.PlanLimitExceededException(
                FinancesPlanGate.FEATURE_MEMBER_INVITES, 0, null, "blocked"))
                .when(planGate).requireMemberInvite(owner);

        assertThatThrownBy(() -> service.invite(accountId, new InviteAccountMemberRequest("novo@example.com")))
                .isInstanceOf(CustomExceptions.PlanLimitExceededException.class)
                .hasMessage("blocked");

        verify(planGate).requireMemberInvite(owner);
        verifyNoInteractions(members, users, notifier);
    }

    @Test
    void inviteCreatesPendingMemberNotifiesAndTrimsEmail() {
        UserContext.setUser(userId);
        when(accounts.requireAccount(accountId)).thenReturn(account(userId, "Casa"));
        when(users.findByEmail("novo@example.com")).thenReturn(Optional.empty());
        when(members.findByAccountIdAndEmail(accountId, "novo@example.com")).thenReturn(Optional.empty());
        when(members.save(any(FinanceAccountMember.class))).thenAnswer(inv -> inv.getArgument(0));
        when(users.findById(userId)).thenReturn(Optional.of(profile(userId, "Dono", "dono@example.com")));

        LocalDateTime before = LocalDateTime.now(ZoneOffset.UTC);
        AccountMemberResponse response = service.invite(accountId,
                new InviteAccountMemberRequest("  Novo@Example.com "));
        LocalDateTime after = LocalDateTime.now(ZoneOffset.UTC);

        assertThat(response.email()).isEqualTo("novo@example.com");
        assertThat(response.status()).isEqualTo("PENDING");
        assertThat(response.token()).matches("[0-9a-f]{48}");
        assertThat(response.acceptedAt()).isNull();
        assertThat(response.expiresAt()).isAfterOrEqualTo(before.plusHours(24));
        assertThat(response.expiresAt()).isBeforeOrEqualTo(after.plusHours(24));

        ArgumentCaptor<FinanceAccountMember> captor = ArgumentCaptor.forClass(FinanceAccountMember.class);
        verify(members).save(captor.capture());
        assertThat(captor.getValue().getEmail()).isEqualTo("novo@example.com");
        assertThat(captor.getValue().getStatus()).isEqualTo(AccountMemberStatus.PENDING);
        verify(notifier).sendInvite("novo@example.com", null, null, "Dono", "Casa", response.token());
    }

    @Test
    void inviteRejectsNonOwner() {
        UUID owner = UUID.randomUUID();
        UserContext.setUser(userId);
        when(accounts.requireAccount(accountId)).thenReturn(account(owner, "Casa"));

        assertThatThrownBy(() -> service.invite(accountId, new InviteAccountMemberRequest("a@example.com")))
                .isInstanceOf(CustomExceptions.ForbiddenException.class)
                .hasMessage("Only the account owner can manage members");

        verifyNoInteractions(members, notifier, users);
    }

    @Test
    void inviteRejectsEmailThatAlreadyHasAccess() {
        UserContext.setUser(userId);
        when(accounts.requireAccount(accountId)).thenReturn(account(userId, "Casa"));
        when(users.findByEmail("ativo@example.com")).thenReturn(Optional.empty());
        when(members.findByAccountIdAndEmail(accountId, "ativo@example.com"))
                .thenReturn(Optional.of(member(UUID.randomUUID(), "ativo@example.com", AccountMemberStatus.ACTIVE)));

        assertThatThrownBy(() -> service.invite(accountId, new InviteAccountMemberRequest("ativo@example.com")))
                .isInstanceOf(CustomExceptions.ConflictException.class)
                .hasMessage("This e-mail already has access to the account");

        verify(members, never()).save(any());
        verifyNoInteractions(notifier);
    }

    @Test
    void inviteRejectsAccountOwnerByProfileId() {
        UserContext.setUser(userId);
        when(accounts.requireAccount(accountId)).thenReturn(account(userId, "Casa"));
        when(users.findByEmail("dono@example.com")).thenReturn(Optional.of(profile(userId, "Dono", "dono@example.com")));
        when(members.findByAccountIdAndEmail(accountId, "dono@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.invite(accountId, new InviteAccountMemberRequest("dono@example.com")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("The account owner cannot be invited");

        verify(members, never()).save(any());
        verifyNoInteractions(notifier);
    }

    @Test
    void inviteRejectsUserAlreadyLinkedToAnotherInvite() {
        UserContext.setUser(userId);
        UUID invited = UUID.randomUUID();
        UUID existingId = UUID.randomUUID();
        when(accounts.requireAccount(accountId)).thenReturn(account(userId, "Casa"));
        when(users.findByEmail("ana@example.com")).thenReturn(Optional.of(profile(invited, "Ana", "ana@example.com")));
        FinanceAccountMember existing = member(existingId, "ana@example.com", AccountMemberStatus.PENDING);
        when(members.findByAccountIdAndEmail(accountId, "ana@example.com")).thenReturn(Optional.of(existing));
        FinanceAccountMember other = member(UUID.randomUUID(), "outra@example.com", AccountMemberStatus.PENDING);
        when(members.findByAccountIdAndUserId(accountId, invited)).thenReturn(Optional.of(other));

        assertThatThrownBy(() -> service.invite(accountId, new InviteAccountMemberRequest("ana@example.com")))
                .isInstanceOf(CustomExceptions.ConflictException.class)
                .hasMessage("This user is already linked to the account");

        verify(members, never()).save(any());
        verifyNoInteractions(notifier);
    }

    @Test
    void inviteReusesPendingInviteAndAppliesProfileName() {
        UserContext.setUser(userId);
        UUID invited = UUID.randomUUID();
        UUID existingId = UUID.randomUUID();
        when(accounts.requireAccount(accountId)).thenReturn(account(userId, "Casa"));
        when(users.findByEmail("ana@example.com")).thenReturn(Optional.of(profile(invited, "Ana", "ana@example.com")));
        FinanceAccountMember existing = member(existingId, "ana@example.com", AccountMemberStatus.PENDING);
        existing.setName("Nome antigo");
        existing.setUserId(null);
        when(members.findByAccountIdAndEmail(accountId, "ana@example.com")).thenReturn(Optional.of(existing));
        when(members.findByAccountIdAndUserId(accountId, invited)).thenReturn(Optional.of(existing));
        when(members.save(existing)).thenReturn(existing);
        when(users.findById(userId)).thenReturn(Optional.empty());

        AccountMemberResponse response = service.invite(accountId,
                new InviteAccountMemberRequest("ana@example.com"));

        assertThat(response.name()).isEqualTo("Ana");
        assertThat(response.userId()).isEqualTo(invited);
        assertThat(response.token()).isNotBlank().isNotEqualTo("old-token");
        assertThat(existing.getAcceptedAt()).isNull();
        verify(notifier).sendInvite("ana@example.com", "Ana", invited, "Um usuário do Finanças", "Casa",
                response.token());
    }

    @Test
    void inviteKeepsExistingNameWhenProfileUsernameIsBlank() {
        UserContext.setUser(userId);
        UUID invited = UUID.randomUUID();
        UUID existingId = UUID.randomUUID();
        when(accounts.requireAccount(accountId)).thenReturn(account(userId, "Casa"));
        when(users.findByEmail("ana@example.com")).thenReturn(Optional.of(profile(invited, "   ", "ana@example.com")));
        FinanceAccountMember existing = member(existingId, "ana@example.com", AccountMemberStatus.PENDING);
        existing.setName("Mantido");
        when(members.findByAccountIdAndEmail(accountId, "ana@example.com")).thenReturn(Optional.of(existing));
        when(members.findByAccountIdAndUserId(accountId, invited)).thenReturn(Optional.of(existing));
        when(members.save(existing)).thenReturn(existing);
        when(users.findById(userId)).thenReturn(Optional.of(profile(userId, "Dono", "dono@example.com")));

        AccountMemberResponse response = service.invite(accountId,
                new InviteAccountMemberRequest("ana@example.com"));

        assertThat(response.name()).isEqualTo("Mantido");
    }

    @Test
    void inviteUsesDefaultTtlWhenConfiguredValueIsNotPositive() {
        service = new AccountMemberServiceImpl(accounts, accountRepository, members, users, notifier, planGate, 0);
        UserContext.setUser(userId);
        when(accounts.requireAccount(accountId)).thenReturn(account(userId, "Casa"));
        when(users.findByEmail("novo@example.com")).thenReturn(Optional.empty());
        when(members.findByAccountIdAndEmail(accountId, "novo@example.com")).thenReturn(Optional.empty());
        when(members.save(any(FinanceAccountMember.class))).thenAnswer(inv -> inv.getArgument(0));
        when(users.findById(userId)).thenReturn(Optional.of(profile(userId, "Dono", "dono@example.com")));

        LocalDateTime before = LocalDateTime.now(ZoneOffset.UTC);
        AccountMemberResponse response = service.invite(accountId, new InviteAccountMemberRequest("novo@example.com"));
        LocalDateTime after = LocalDateTime.now(ZoneOffset.UTC);

        assertThat(response.expiresAt()).isAfterOrEqualTo(before.plusHours(168));
        assertThat(response.expiresAt()).isBeforeOrEqualTo(after.plusHours(168));
    }

    @Test
    void resendRotatesTokenForPendingInvite() {
        UUID memberId = UUID.randomUUID();
        UserContext.setUser(userId);
        when(accounts.requireAccount(accountId)).thenReturn(account(userId, "Casa"));
        FinanceAccountMember pending = member(memberId, "ana@example.com", AccountMemberStatus.PENDING);
        when(members.findByIdAndAccountId(memberId, accountId)).thenReturn(Optional.of(pending));
        when(members.save(pending)).thenReturn(pending);
        when(users.findById(userId)).thenReturn(Optional.of(profile(userId, "Dono", "dono@example.com")));

        AccountMemberResponse response = service.resend(accountId, memberId);

        assertThat(response.status()).isEqualTo("PENDING");
        assertThat(response.token()).isNotBlank().isNotEqualTo("old-token");
        assertThat(pending.getExpiresAt()).isAfter(LocalDateTime.now(ZoneOffset.UTC));
        verify(notifier).sendInvite("ana@example.com", null, null, "Dono", "Casa", response.token());
    }

    @Test
    void resendAllowsExpiredInvite() {
        UUID memberId = UUID.randomUUID();
        UserContext.setUser(userId);
        when(accounts.requireAccount(accountId)).thenReturn(account(userId, "Casa"));
        FinanceAccountMember expired = member(memberId, "ana@example.com", AccountMemberStatus.EXPIRED);
        when(members.findByIdAndAccountId(memberId, accountId)).thenReturn(Optional.of(expired));
        when(members.save(expired)).thenReturn(expired);
        when(users.findById(userId)).thenReturn(Optional.empty());

        AccountMemberResponse response = service.resend(accountId, memberId);

        assertThat(response.status()).isEqualTo("PENDING");
        assertThat(expired.getStatus()).isEqualTo(AccountMemberStatus.PENDING);
        assertThat(expired.getToken()).isNotBlank();
    }

    @Test
    void resendRejectsNonPendingInvite() {
        UUID memberId = UUID.randomUUID();
        UserContext.setUser(userId);
        when(accounts.requireAccount(accountId)).thenReturn(account(userId, "Casa"));
        when(members.findByIdAndAccountId(memberId, accountId))
                .thenReturn(Optional.of(member(memberId, "ana@example.com", AccountMemberStatus.ACTIVE)));

        assertThatThrownBy(() -> service.resend(accountId, memberId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Only pending invitations can be resent");

        verify(members, never()).save(any());
        verifyNoInteractions(notifier);
    }

    @Test
    void resendChecksOwnerPlanAndPropagatesPlanLimitExceeded() {
        UUID memberId = UUID.randomUUID();
        UserContext.setUser(userId);
        when(accounts.requireAccount(accountId)).thenReturn(account(userId, "Casa"));
        FinanceAccountMember pending = member(memberId, "ana@example.com", AccountMemberStatus.PENDING);
        when(members.findByIdAndAccountId(memberId, accountId)).thenReturn(Optional.of(pending));
        doThrow(new CustomExceptions.PlanLimitExceededException(
                FinancesPlanGate.FEATURE_MEMBER_INVITES, 0, null, "blocked"))
                .when(planGate).requireMemberInvite(userId);

        assertThatThrownBy(() -> service.resend(accountId, memberId))
                .isInstanceOf(CustomExceptions.PlanLimitExceededException.class)
                .hasMessage("blocked");

        verify(planGate).requireMemberInvite(userId);
        verify(members, never()).save(any());
        verifyNoInteractions(notifier);
    }

    @Test
    void resendRejectsUnknownMemberAndNonOwner() {
        UUID memberId = UUID.randomUUID();
        UserContext.setUser(userId);
        when(accounts.requireAccount(accountId)).thenReturn(account(userId, "Casa"));
        when(members.findByIdAndAccountId(memberId, accountId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.resend(accountId, memberId))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("FinanceAccountMember não encontrado: " + memberId);

        when(accounts.requireAccount(accountId)).thenReturn(account(UUID.randomUUID(), "Casa"));
        assertThatThrownBy(() -> service.resend(accountId, memberId))
                .isInstanceOf(CustomExceptions.ForbiddenException.class)
                .hasMessage("Only the account owner can manage members");
    }

    @Test
    void revokeActiveMemberSendsRemovalEmail() {
        UUID memberId = UUID.randomUUID();
        UUID memberUserId = UUID.randomUUID();
        UserContext.setUser(userId);
        when(accounts.requireAccount(accountId)).thenReturn(account(userId, "Casa"));
        FinanceAccountMember active = member(memberId, "ana@example.com", AccountMemberStatus.ACTIVE);
        active.setName("Ana");
        active.setUserId(memberUserId);
        when(members.findByIdAndAccountId(memberId, accountId)).thenReturn(Optional.of(active));
        when(members.save(active)).thenReturn(active);
        when(users.findById(userId)).thenReturn(Optional.of(profile(userId, "Dono", "dono@example.com")));

        service.revoke(accountId, memberId);

        assertThat(active.getStatus()).isEqualTo(AccountMemberStatus.REVOKED);
        assertThat(active.getToken()).isNull();
        verify(notifier).sendRemoval("ana@example.com", "Ana", memberUserId, "Dono", "Casa");
    }

    @Test
    void revokePendingMemberDoesNotSendEmail() {
        UUID memberId = UUID.randomUUID();
        UserContext.setUser(userId);
        when(accounts.requireAccount(accountId)).thenReturn(account(userId, "Casa"));
        FinanceAccountMember pending = member(memberId, "ana@example.com", AccountMemberStatus.PENDING);
        when(members.findByIdAndAccountId(memberId, accountId)).thenReturn(Optional.of(pending));
        when(members.save(pending)).thenReturn(pending);

        service.revoke(accountId, memberId);

        assertThat(pending.getStatus()).isEqualTo(AccountMemberStatus.REVOKED);
        assertThat(pending.getToken()).isNull();
        verifyNoInteractions(notifier, users);
    }

    @Test
    void revokeRejectsDeclinedInviteAndNonOwner() {
        UUID memberId = UUID.randomUUID();
        UserContext.setUser(userId);
        when(accounts.requireAccount(accountId)).thenReturn(account(userId, "Casa"));
        when(members.findByIdAndAccountId(memberId, accountId))
                .thenReturn(Optional.of(member(memberId, "ana@example.com", AccountMemberStatus.DECLINED)));

        assertThatThrownBy(() -> service.revoke(accountId, memberId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("This invitation can no longer be cancelled");
        verify(members, never()).save(any());

        when(accounts.requireAccount(accountId)).thenReturn(account(UUID.randomUUID(), "Casa"));
        assertThatThrownBy(() -> service.revoke(accountId, memberId))
                .isInstanceOf(CustomExceptions.ForbiddenException.class)
                .hasMessage("Only the account owner can manage members");
    }

    @Test
    void acceptTokenActivatesInviteWhenEmailMatches() {
        UUID memberId = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        UserContext.setUser(userId);
        FinanceAccountMember pending = member(memberId, "ana@example.com", AccountMemberStatus.PENDING);
        pending.setToken("tok");
        when(members.findByToken("tok")).thenReturn(Optional.of(pending));
        when(accountRepository.findById(accountId)).thenReturn(Optional.of(account(owner, "Casa")));
        when(members.existsByAccountIdAndUserIdAndStatus(accountId, userId, AccountMemberStatus.ACTIVE))
                .thenReturn(false);
        when(users.findById(userId)).thenReturn(Optional.of(profile(userId, "Ana", "ana@example.com")));
        when(members.save(pending)).thenReturn(pending);

        service.accept(new AccountInviteActionRequest(" tok "));

        assertThat(pending.getStatus()).isEqualTo(AccountMemberStatus.ACTIVE);
        assertThat(pending.getUserId()).isEqualTo(userId);
        assertThat(pending.getName()).isEqualTo("Ana");
        assertThat(pending.getToken()).isNull();
        assertThat(pending.getAcceptedAt()).isNotNull();
        verify(members).save(pending);
    }

    @Test
    void acceptRejectsUnknownOrBlankToken() {
        UserContext.setUser(userId);
        when(members.findByToken("missing")).thenReturn(Optional.empty());
        when(members.findByToken("")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.accept(new AccountInviteActionRequest("missing")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invitation not found or expired");
        assertThatThrownBy(() -> service.accept(new AccountInviteActionRequest(null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invitation not found or expired");

        verify(members).findByToken("");
    }

    @Test
    void acceptRejectsNonPendingToken() {
        UserContext.setUser(userId);
        when(members.findByToken("tok"))
                .thenReturn(Optional.of(member(UUID.randomUUID(), "ana@example.com", AccountMemberStatus.ACTIVE)));

        assertThatThrownBy(() -> service.accept(new AccountInviteActionRequest("tok")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invitation is no longer valid");

        verify(members, never()).save(any());
    }

    @Test
    void acceptRejectsMissingAccount() {
        UserContext.setUser(userId);
        FinanceAccountMember pending = member(UUID.randomUUID(), "ana@example.com", AccountMemberStatus.PENDING);
        when(members.findByToken("tok")).thenReturn(Optional.of(pending));
        when(accountRepository.findById(accountId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.accept(new AccountInviteActionRequest("tok")))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("FinanceAccount não encontrado: " + accountId);
    }

    @Test
    void acceptRejectsOwnerAcceptingOwnInvite() {
        UserContext.setUser(userId);
        FinanceAccountMember pending = member(UUID.randomUUID(), "ana@example.com", AccountMemberStatus.PENDING);
        when(members.findByToken("tok")).thenReturn(Optional.of(pending));
        when(accountRepository.findById(accountId)).thenReturn(Optional.of(account(userId, "Casa")));

        assertThatThrownBy(() -> service.accept(new AccountInviteActionRequest("tok")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("The account owner cannot accept their own invitation");

        verifyNoInteractions(users);
        verify(members, never()).save(any());
    }

    @Test
    void acceptRejectsWhenCallerAlreadyHasAccess() {
        UserContext.setUser(userId);
        FinanceAccountMember pending = member(UUID.randomUUID(), "ana@example.com", AccountMemberStatus.PENDING);
        when(members.findByToken("tok")).thenReturn(Optional.of(pending));
        when(accountRepository.findById(accountId)).thenReturn(Optional.of(account(UUID.randomUUID(), "Casa")));
        when(members.existsByAccountIdAndUserIdAndStatus(accountId, userId, AccountMemberStatus.ACTIVE))
                .thenReturn(true);

        assertThatThrownBy(() -> service.accept(new AccountInviteActionRequest("tok")))
                .isInstanceOf(CustomExceptions.ConflictException.class)
                .hasMessage("You already have access to this account");

        verifyNoInteractions(users);
    }

    @Test
    void acceptRejectsUnverifiableEmailWhenProfileAndUserIdAreMissing() {
        UserContext.setUser(userId);
        FinanceAccountMember pending = member(UUID.randomUUID(), "ana@example.com", AccountMemberStatus.PENDING);
        when(members.findByToken("tok")).thenReturn(Optional.of(pending));
        when(accountRepository.findById(accountId)).thenReturn(Optional.of(account(UUID.randomUUID(), "Casa")));
        when(members.existsByAccountIdAndUserIdAndStatus(accountId, userId, AccountMemberStatus.ACTIVE))
                .thenReturn(false);
        when(users.findById(userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.accept(new AccountInviteActionRequest("tok")))
                .isInstanceOf(CustomExceptions.ForbiddenException.class)
                .hasMessage("Could not verify the invitation e-mail");

        verify(members, never()).save(any());
    }

    @Test
    void acceptRejectsEmailMismatch() {
        UserContext.setUser(userId);
        FinanceAccountMember pending = member(UUID.randomUUID(), "ana@example.com", AccountMemberStatus.PENDING);
        when(members.findByToken("tok")).thenReturn(Optional.of(pending));
        when(accountRepository.findById(accountId)).thenReturn(Optional.of(account(UUID.randomUUID(), "Casa")));
        when(members.existsByAccountIdAndUserIdAndStatus(accountId, userId, AccountMemberStatus.ACTIVE))
                .thenReturn(false);
        when(users.findById(userId)).thenReturn(Optional.of(profile(userId, "Outra", "outra@example.com")));

        assertThatThrownBy(() -> service.accept(new AccountInviteActionRequest("tok")))
                .isInstanceOf(CustomExceptions.ForbiddenException.class)
                .hasMessage("This invitation was sent to another e-mail");

        verify(members, never()).save(any());
    }

    @Test
    void acceptRejectsInviteAddressedToAnotherUser() {
        UserContext.setUser(userId);
        FinanceAccountMember pending = member(UUID.randomUUID(), "ana@example.com", AccountMemberStatus.PENDING);
        pending.setUserId(UUID.randomUUID());
        when(members.findByToken("tok")).thenReturn(Optional.of(pending));
        when(accountRepository.findById(accountId)).thenReturn(Optional.of(account(UUID.randomUUID(), "Casa")));
        when(members.existsByAccountIdAndUserIdAndStatus(accountId, userId, AccountMemberStatus.ACTIVE))
                .thenReturn(false);
        when(users.findById(userId)).thenReturn(Optional.of(profile(userId, "Ana", "ana@example.com")));

        assertThatThrownBy(() -> service.accept(new AccountInviteActionRequest("tok")))
                .isInstanceOf(CustomExceptions.ForbiddenException.class)
                .hasMessage("This invitation was sent to another user");

        verify(members, never()).save(any());
    }

    @Test
    void acceptAllowsMatchingUserIdEvenWithoutProfile() {
        UserContext.setUser(userId);
        FinanceAccountMember pending = member(UUID.randomUUID(), "ana@example.com", AccountMemberStatus.PENDING);
        pending.setUserId(userId);
        pending.setName("Ana");
        when(members.findByToken("tok")).thenReturn(Optional.of(pending));
        when(accountRepository.findById(accountId)).thenReturn(Optional.of(account(UUID.randomUUID(), "Casa")));
        when(members.existsByAccountIdAndUserIdAndStatus(accountId, userId, AccountMemberStatus.ACTIVE))
                .thenReturn(false);
        when(users.findById(userId)).thenReturn(Optional.empty());
        when(members.save(pending)).thenReturn(pending);

        service.accept(new AccountInviteActionRequest("tok"));

        assertThat(pending.getStatus()).isEqualTo(AccountMemberStatus.ACTIVE);
        assertThat(pending.getUserId()).isEqualTo(userId);
        assertThat(pending.getName()).isEqualTo("Ana");
        assertThat(pending.getAcceptedAt()).isNotNull();
    }

    @Test
    void declineTokenAnswersDeclinedAndClearsToken() {
        UserContext.setUser(userId);
        FinanceAccountMember pending = member(UUID.randomUUID(), "ana@example.com", AccountMemberStatus.PENDING);
        when(members.findByToken("tok")).thenReturn(Optional.of(pending));
        when(members.save(pending)).thenReturn(pending);

        service.decline(new AccountInviteActionRequest("tok"));

        assertThat(pending.getStatus()).isEqualTo(AccountMemberStatus.DECLINED);
        assertThat(pending.getToken()).isNull();
        verify(members).save(pending);
    }

    @Test
    void acceptByIdActivatesInviteForAddressedUser() {
        UUID inviteId = UUID.randomUUID();
        UserContext.setUser(userId);
        FinanceAccountMember pending = member(inviteId, "ana@example.com", AccountMemberStatus.PENDING);
        pending.setUserId(userId);
        when(members.findById(inviteId)).thenReturn(Optional.of(pending));
        when(accountRepository.findById(accountId)).thenReturn(Optional.of(account(UUID.randomUUID(), "Casa")));
        when(members.existsByAccountIdAndUserIdAndStatus(accountId, userId, AccountMemberStatus.ACTIVE))
                .thenReturn(false);
        when(users.findById(userId)).thenReturn(Optional.empty());
        when(members.save(pending)).thenReturn(pending);

        service.acceptById(inviteId);

        assertThat(pending.getStatus()).isEqualTo(AccountMemberStatus.ACTIVE);
        assertThat(pending.getUserId()).isEqualTo(userId);
        assertThat(pending.getAcceptedAt()).isNotNull();
    }

    @Test
    void acceptByIdMatchesInviteeByEmail() {
        UUID inviteId = UUID.randomUUID();
        UserContext.setUser(userId);
        FinanceAccountMember pending = member(inviteId, "ana@example.com", AccountMemberStatus.PENDING);
        when(members.findById(inviteId)).thenReturn(Optional.of(pending));
        when(users.findById(userId)).thenReturn(Optional.of(profile(userId, "Ana", " ANA@Example.com ")));
        when(accountRepository.findById(accountId)).thenReturn(Optional.of(account(UUID.randomUUID(), "Casa")));
        when(members.existsByAccountIdAndUserIdAndStatus(accountId, userId, AccountMemberStatus.ACTIVE))
                .thenReturn(false);
        when(members.save(pending)).thenReturn(pending);

        service.acceptById(inviteId);

        assertThat(pending.getStatus()).isEqualTo(AccountMemberStatus.ACTIVE);
        assertThat(pending.getName()).isEqualTo("Ana");
        assertThat(pending.getToken()).isNull();
    }

    @Test
    void acceptByIdRejectsUnknownNonPendingAndWrongUser() {
        UUID inviteId = UUID.randomUUID();
        UserContext.setUser(userId);

        when(members.findById(inviteId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.acceptById(inviteId))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("FinanceAccountMember não encontrado: " + inviteId);

        FinanceAccountMember active = member(inviteId, "ana@example.com", AccountMemberStatus.ACTIVE);
        when(members.findById(inviteId)).thenReturn(Optional.of(active));
        assertThatThrownBy(() -> service.acceptById(inviteId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invitation is no longer valid");

        FinanceAccountMember otherUser = member(inviteId, "ana@example.com", AccountMemberStatus.PENDING);
        otherUser.setUserId(UUID.randomUUID());
        when(members.findById(inviteId)).thenReturn(Optional.of(otherUser));
        assertThatThrownBy(() -> service.acceptById(inviteId))
                .isInstanceOf(CustomExceptions.ForbiddenException.class)
                .hasMessage("This invitation was sent to another user");
    }

    @Test
    void acceptByIdRejectsEmailMismatchAndMissingProfileForUnlinkedInvite() {
        UUID inviteId = UUID.randomUUID();
        UserContext.setUser(userId);
        FinanceAccountMember pending = member(inviteId, "ana@example.com", AccountMemberStatus.PENDING);
        when(members.findById(inviteId)).thenReturn(Optional.of(pending));

        when(users.findById(userId)).thenReturn(Optional.of(profile(userId, "Outra", "outra@example.com")));
        assertThatThrownBy(() -> service.acceptById(inviteId))
                .isInstanceOf(CustomExceptions.ForbiddenException.class)
                .hasMessage("This invitation was sent to another e-mail");

        when(users.findById(userId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.acceptById(inviteId))
                .isInstanceOf(CustomExceptions.ForbiddenException.class)
                .hasMessage("This invitation was sent to another e-mail");

        verify(members, never()).save(any());
    }

    @Test
    void declineByIdDeclinesForAddressedUserAndRejectsOthers() {
        UUID inviteId = UUID.randomUUID();
        UUID otherUser = UUID.randomUUID();
        UserContext.setUser(userId);
        FinanceAccountMember pending = member(inviteId, "ana@example.com", AccountMemberStatus.PENDING);
        pending.setUserId(userId);
        when(members.findById(inviteId)).thenReturn(Optional.of(pending));
        when(members.save(pending)).thenReturn(pending);

        service.declineById(inviteId);

        assertThat(pending.getStatus()).isEqualTo(AccountMemberStatus.DECLINED);
        assertThat(pending.getToken()).isNull();

        FinanceAccountMember wrongUser = member(inviteId, "ana@example.com", AccountMemberStatus.PENDING);
        wrongUser.setUserId(otherUser);
        when(members.findById(inviteId)).thenReturn(Optional.of(wrongUser));
        assertThatThrownBy(() -> service.declineById(inviteId))
                .isInstanceOf(CustomExceptions.ForbiddenException.class)
                .hasMessage("This invitation was sent to another user");
    }

    @Test
    void incomingMergesInvitesByUserAndEmailAndSkipsMissingAccounts() {
        UUID owner = UUID.randomUUID();
        UserContext.setUser(userId);
        UUID inviteId = UUID.randomUUID();
        FinanceAccountMember byUser = member(inviteId, "eu@example.com", AccountMemberStatus.PENDING);
        byUser.setExpiresAt(LocalDateTime.of(2026, 12, 1, 10, 0));
        FinanceAccountMember duplicate = member(inviteId, "eu@example.com", AccountMemberStatus.PENDING);
        duplicate.setExpiresAt(LocalDateTime.of(2026, 12, 1, 10, 0));
        FinanceAccountMember orphan = member(UUID.randomUUID(), "eu@example.com", AccountMemberStatus.PENDING);
        orphan.setAccountId("ACC-ORPHAN");
        when(members.findAllByUserIdAndStatus(userId, AccountMemberStatus.PENDING)).thenReturn(List.of(byUser));
        when(users.findById(userId)).thenReturn(Optional.of(profile(userId, "Eu", " EU@Example.com ")));
        when(members.findAllByEmailAndStatus("eu@example.com", AccountMemberStatus.PENDING))
                .thenReturn(List.of(duplicate, orphan));
        when(accountRepository.findById(accountId)).thenReturn(Optional.of(account(owner, "Casa")));
        when(accountRepository.findById("ACC-ORPHAN")).thenReturn(Optional.empty());
        when(users.findById(owner)).thenReturn(Optional.of(profile(owner, "Dono", "dono@example.com")));

        List<IncomingAccountInviteResponse> result = service.incoming();

        assertThat(result).hasSize(1);
        IncomingAccountInviteResponse invite = result.get(0);
        assertThat(invite.id()).isEqualTo(inviteId);
        assertThat(invite.accountId()).isEqualTo(accountId);
        assertThat(invite.accountName()).isEqualTo("Casa");
        assertThat(invite.ownerId()).isEqualTo(owner);
        assertThat(invite.ownerName()).isEqualTo("Dono");
        assertThat(invite.ownerEmail()).isEqualTo("dono@example.com");
        assertThat(invite.email()).isEqualTo("eu@example.com");
        assertThat(invite.expiresAt()).isEqualTo(LocalDateTime.of(2026, 12, 1, 10, 0));
        verify(members).expireDue(any(LocalDateTime.class));
    }

    @Test
    void incomingToleratesMissingCallerAndOwnerProfiles() {
        UUID owner = UUID.randomUUID();
        UserContext.setUser(userId);
        FinanceAccountMember byUser = member(UUID.randomUUID(), "eu@example.com", AccountMemberStatus.PENDING);
        when(members.findAllByUserIdAndStatus(userId, AccountMemberStatus.PENDING)).thenReturn(List.of(byUser));
        when(users.findById(userId)).thenReturn(Optional.empty());
        when(accountRepository.findById(accountId)).thenReturn(Optional.of(account(owner, "Casa")));
        when(users.findById(owner)).thenReturn(Optional.empty());

        List<IncomingAccountInviteResponse> result = service.incoming();

        assertThat(result).hasSize(1);
        assertThat(result.get(0).ownerName()).isNull();
        assertThat(result.get(0).ownerEmail()).isNull();
        verify(members, never()).findAllByEmailAndStatus(anyString(), any());
    }
}
