package com.edu.silva.payments.services;

import com.edu.silva.payments.client.UserProfile;
import com.edu.silva.payments.client.UsersClient;
import com.edu.silva.payments.domain.dtos.ConnectAccountResponse;
import com.edu.silva.payments.domain.entities.ConnectedAccount;
import com.edu.silva.payments.exceptions.PaymentExceptions;
import com.edu.silva.payments.gateway.StripePaymentGateway;
import com.edu.silva.payments.gateway.StripePaymentGateway.CreateExpressAccountCommand;
import com.edu.silva.payments.gateway.StripePaymentGateway.StripeAccountState;
import com.edu.silva.payments.gateway.StripePaymentGateway.StripeWebhookEvent;
import com.edu.silva.payments.infra.connect.ConnectSettings;
import com.edu.silva.payments.repositories.ConnectedAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ConnectServiceTest {

    @Mock
    private ConnectedAccountRepository repository;
    @Mock
    private StripePaymentGateway stripeGateway;
    @Mock
    private UsersClient usersClient;

    private ConnectService service;
    private UUID userId;
    private ConnectSettings settings;

    @BeforeEach
    void setUp() {
        settings = new ConnectSettings(
                "BR", "https://app.example.com", null, null, new BigDecimal("3.99"), 39L);
        service = new ConnectService(repository, stripeGateway, usersClient, settings);
        userId = UUID.randomUUID();
    }

    private ConnectedAccount account(boolean charges, boolean payouts, boolean details) {
        ConnectedAccount account = new ConnectedAccount();
        account.setId(UUID.randomUUID());
        account.setUserId(userId);
        account.setStripeAccountId("acct_1");
        account.setChargesEnabled(charges);
        account.setPayoutsEnabled(payouts);
        account.setDetailsSubmitted(details);
        account.setCountry("BR");
        return account;
    }

    private StripeAccountState state(String id, boolean charges, boolean payouts, boolean details) {
        return new StripeAccountState(id, charges, payouts, details,
                List.of("external_account", "business_profile.url"), "requirements.past_due",
                "BR", "owner@example.com");
    }

    @Test
    void shouldReturnEmptyStatusWhenAccountMissing() {
        when(repository.findByUserId(userId)).thenReturn(Optional.empty());

        ConnectAccountResponse response = service.getStatus(userId);

        assertThat(response.accountExists()).isFalse();
        assertThat(response.ready()).isFalse();
        assertThat(response.requirementsDue()).isEmpty();
        assertThat(response.cardFeePercent()).isEqualByComparingTo("3.99");
        assertThat(response.cardFeeFixedCents()).isEqualTo(39L);
        verifyNoInteractions(stripeGateway);
    }

    @Test
    void shouldRefreshStoredAccountBeforeReturningStatus() {
        ConnectedAccount account = account(false, false, false);
        when(repository.findByUserId(userId)).thenReturn(Optional.of(account));
        when(stripeGateway.retrieveAccount("acct_1")).thenReturn(state("acct_1", true, true, true));

        ConnectAccountResponse response = service.getStatus(userId);

        assertThat(response.accountExists()).isTrue();
        assertThat(response.ready()).isTrue();
        assertThat(response.chargesEnabled()).isTrue();
        assertThat(response.payoutsEnabled()).isTrue();
        assertThat(response.detailsSubmitted()).isTrue();
        assertThat(response.requirementsDue())
                .containsExactly("external_account", "business_profile.url");
        assertThat(response.disabledReason()).isEqualTo("requirements.past_due");
        assertThat(response.country()).isEqualTo("BR");
        assertThat(response.cardFeePercent()).isEqualByComparingTo("3.99");
        assertThat(response.cardFeeFixedCents()).isEqualTo(39L);
        assertThat(account.getEmail()).isEqualTo("owner@example.com");
        verify(repository).saveAndFlush(account);
    }

    @Test
    void shouldKeepLastKnownStatusWhenRefreshFails() {
        ConnectedAccount account = account(true, true, true);
        account.setRequirements(List.of("external_account"));
        when(repository.findByUserId(userId)).thenReturn(Optional.of(account));
        when(stripeGateway.retrieveAccount("acct_1"))
                .thenThrow(new PaymentExceptions.PaymentGatewayException("indisponível"));

        ConnectAccountResponse response = service.getStatus(userId);

        assertThat(response.ready()).isTrue();
        assertThat(response.requirementsDue()).containsExactly("external_account");
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void shouldRejectPaymentLinkCreationWhenAccountMissing() {
        when(repository.findByUserId(userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.requireReadyStripeAccountId(userId))
                .isInstanceOf(PaymentExceptions.ConflictException.class)
                .hasMessageContaining("Cadastre seus recebimentos");
    }

    @Test
    void shouldRejectPaymentLinkCreationWhenOnboardingIncomplete() {
        when(repository.findByUserId(userId)).thenReturn(Optional.of(account(true, false, true)));

        assertThatThrownBy(() -> service.requireReadyStripeAccountId(userId))
                .isInstanceOf(PaymentExceptions.ConflictException.class)
                .hasMessageContaining("Conclua o cadastro de recebimentos");
    }

    @Test
    void shouldReturnStripeAccountIdWhenReady() {
        when(repository.findByUserId(userId)).thenReturn(Optional.of(account(true, true, true)));

        assertThat(service.requireReadyStripeAccountId(userId)).isEqualTo("acct_1");
    }

    @Test
    void shouldStartOnboardingForExistingAccountWithConfiguredUrls() {
        when(repository.findByUserId(userId)).thenReturn(Optional.of(account(false, false, false)));
        when(stripeGateway.createAccountOnboardingLink("acct_1",
                "https://app.example.com/app/budgets/settings/payments?connect=refresh",
                "https://app.example.com/app/budgets/settings/payments?connect=return"))
                .thenReturn("https://connect.stripe.com/setup/abc");

        String url = service.startOnboarding(userId);

        assertThat(url).isEqualTo("https://connect.stripe.com/setup/abc");
        verifyNoInteractions(usersClient);
    }

    @Test
    void shouldCreateExpressAccountAndPersistBeforeOnboardingWhenMissing() {
        when(repository.findByUserId(userId)).thenReturn(Optional.empty());
        when(usersClient.findProfiles(List.of(userId))).thenReturn(Map.of(
                userId, new UserProfile(userId, "maria", "maria@example.com", List.of("USER"), "ACTIVE")));
        when(stripeGateway.createExpressAccount(any()))
                .thenReturn(state("acct_new", false, false, false));
        when(repository.saveAndFlush(any(ConnectedAccount.class))).thenAnswer(inv -> {
            ConnectedAccount saved = inv.getArgument(0);
            saved.setId(UUID.randomUUID());
            return saved;
        });
        when(stripeGateway.createAccountOnboardingLink("acct_new",
                "https://app.example.com/app/budgets/settings/payments?connect=refresh",
                "https://app.example.com/app/budgets/settings/payments?connect=return"))
                .thenReturn("https://connect.stripe.com/setup/new");

        String url = service.startOnboarding(userId);

        assertThat(url).isEqualTo("https://connect.stripe.com/setup/new");
        ArgumentCaptor<CreateExpressAccountCommand> commandCaptor =
                ArgumentCaptor.forClass(CreateExpressAccountCommand.class);
        verify(stripeGateway).createExpressAccount(commandCaptor.capture());
        assertThat(commandCaptor.getValue()).isEqualTo(new CreateExpressAccountCommand(
                userId.toString(), "maria@example.com", null, "BR"));
        ArgumentCaptor<ConnectedAccount> accountCaptor = ArgumentCaptor.forClass(ConnectedAccount.class);
        verify(repository).saveAndFlush(accountCaptor.capture());
        ConnectedAccount saved = accountCaptor.getValue();
        assertThat(saved.getUserId()).isEqualTo(userId);
        assertThat(saved.getStripeAccountId()).isEqualTo("acct_new");
        assertThat(saved.requirements()).containsExactly("external_account", "business_profile.url");
        assertThat(saved.getDisabledReason()).isEqualTo("requirements.past_due");
        assertThat(saved.getEmail()).isEqualTo("owner@example.com");
    }

    @Test
    void shouldStillCreateExpressAccountWhenUsersServiceFails() {
        when(repository.findByUserId(userId)).thenReturn(Optional.empty());
        when(usersClient.findProfiles(List.of(userId)))
                .thenThrow(new PaymentExceptions.UsersClientException("users offline"));
        when(stripeGateway.createExpressAccount(any()))
                .thenReturn(state("acct_no_email", false, false, false));
        when(repository.saveAndFlush(any(ConnectedAccount.class))).thenAnswer(inv -> inv.getArgument(0));
        when(stripeGateway.createAccountOnboardingLink(any(), any(), any()))
                .thenReturn("https://connect.stripe.com/setup/no-email");

        assertThat(service.startOnboarding(userId)).isEqualTo("https://connect.stripe.com/setup/no-email");

        ArgumentCaptor<CreateExpressAccountCommand> commandCaptor =
                ArgumentCaptor.forClass(CreateExpressAccountCommand.class);
        verify(stripeGateway).createExpressAccount(commandCaptor.capture());
        assertThat(commandCaptor.getValue().email()).isNull();
    }

    @Test
    void shouldOpenDashboardForExistingAccount() {
        when(repository.findByUserId(userId)).thenReturn(Optional.of(account(true, true, true)));
        when(stripeGateway.createAccountLoginLink("acct_1"))
                .thenReturn("https://connect.stripe.com/express/abc");

        assertThat(service.startDashboard(userId)).isEqualTo("https://connect.stripe.com/express/abc");
    }

    @Test
    void shouldRejectDashboardWhenAccountNotReady() {
        when(repository.findByUserId(userId)).thenReturn(Optional.of(account(false, false, false)));

        assertThatThrownBy(() -> service.startDashboard(userId))
                .isInstanceOf(PaymentExceptions.ConflictException.class);
        verifyNoInteractions(stripeGateway);
    }

    @Test
    void shouldRejectDashboardWhenAccountMissing() {
        when(repository.findByUserId(userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.startDashboard(userId))
                .isInstanceOf(PaymentExceptions.NotFoundException.class);
        verifyNoInteractions(stripeGateway);
    }

    private StripeWebhookEvent accountEvent(
            String type,
            String connectedAccountId,
            Boolean charges,
            Boolean payouts,
            Boolean details,
            List<String> due,
            String disabledReason,
            Boolean deleted
    ) {
        return new StripeWebhookEvent(
                "evt_" + type, type, null, null, null, null, null,
                null, null, null, null, null, null,
                connectedAccountId, charges, payouts, details, deleted, due,
                disabledReason, "BR", "updated@example.com");
    }

    @Test
    void shouldIgnoreWebhookWithoutConnectedAccountOrUnknownAccount() {
        service.syncFromWebhook(null);
        service.syncFromWebhook(accountEvent("account.updated", " ", true, true, true,
                List.of(), null, false));
        when(repository.findByStripeAccountId("acct_unknown")).thenReturn(Optional.empty());
        service.syncFromWebhook(accountEvent("account.updated", "acct_unknown", true, true, true,
                List.of(), null, false));

        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void shouldSyncAccountUpdatedWebhook() {
        ConnectedAccount account = account(false, false, false);
        when(repository.findByStripeAccountId("acct_1")).thenReturn(Optional.of(account));

        service.syncFromWebhook(accountEvent("account.updated", "acct_1", true, true, true,
                List.of("external_account"), null, false));

        assertThat(account.isChargesEnabled()).isTrue();
        assertThat(account.isPayoutsEnabled()).isTrue();
        assertThat(account.isDetailsSubmitted()).isTrue();
        assertThat(account.requirements()).containsExactly("external_account");
        assertThat(account.getDisabledReason()).isNull();
        assertThat(account.getCountry()).isEqualTo("BR");
        assertThat(account.getEmail()).isEqualTo("updated@example.com");
        verify(repository).saveAndFlush(account);
    }

    @Test
    void shouldDisableAccountOnDeauthorizedWebhook() {
        ConnectedAccount account = account(true, true, true);
        when(repository.findByStripeAccountId("acct_1")).thenReturn(Optional.of(account));

        service.syncFromWebhook(accountEvent("account.application.deauthorized", "acct_1",
                true, true, true, List.of("external_account"), null, true));

        assertThat(account.isChargesEnabled()).isFalse();
        assertThat(account.isPayoutsEnabled()).isFalse();
        assertThat(account.isDetailsSubmitted()).isFalse();
        assertThat(account.requirements()).isEmpty();
        assertThat(account.getDisabledReason()).isEqualTo("Conta desconectada");
        assertThat(account.ready()).isFalse();
        verify(repository).saveAndFlush(account);
    }

    @Test
    void shouldIgnoreOtherAccountWebhookEvents() {
        ConnectedAccount account = account(false, false, false);
        when(repository.findByStripeAccountId("acct_1")).thenReturn(Optional.of(account));

        service.syncFromWebhook(accountEvent("account.external_account.created", "acct_1",
                null, null, null, List.of(), null, null));

        assertThat(account.isChargesEnabled()).isFalse();
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void shouldExposeRequirementsOnlyWhenReady() {
        ConnectedAccount account = account(true, true, true);
        account.setRequirements(List.of("a", "b"));
        assertThat(account.ready()).isTrue();
        assertThat(account.requirements()).containsExactly("a", "b");

        account.setRequirements(List.of());
        assertThat(account.requirements()).isEmpty();
        assertThat(account.getRequirementsDue()).isNull();
    }
}
