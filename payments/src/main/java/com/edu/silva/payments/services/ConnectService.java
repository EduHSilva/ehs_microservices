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
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class ConnectService {

    private static final String EVENT_ACCOUNT_UPDATED = "account.updated";
    private static final String EVENT_ACCOUNT_DEAUTHORIZED = "account.application.deauthorized";

    private final ConnectedAccountRepository repository;
    private final StripePaymentGateway stripeGateway;
    private final UsersClient usersClient;
    private final ConnectSettings settings;

    public ConnectService(
            ConnectedAccountRepository repository,
            StripePaymentGateway stripeGateway,
            UsersClient usersClient,
            ConnectSettings settings
    ) {
        this.repository = repository;
        this.stripeGateway = stripeGateway;
        this.usersClient = usersClient;
        this.settings = settings;
    }

    public ConnectAccountResponse getStatus(UUID userId) {
        Optional<ConnectedAccount> optional = repository.findByUserId(userId);
        if (optional.isEmpty()) {
            return ConnectAccountResponse.empty(settings);
        }
        ConnectedAccount account = optional.get();
        refreshBestEffort(account);
        return ConnectAccountResponse.from(account, settings);
    }

    public String requireReadyStripeAccountId(UUID userId) {
        ConnectedAccount account = repository.findByUserId(userId)
                .orElseThrow(() -> new PaymentExceptions.ConflictException(
                        "Cadastre seus recebimentos no Stripe em Configurações > Pagamentos "
                                + "antes de gerar links de pagamento"));
        if (!account.ready()) {
            throw new PaymentExceptions.ConflictException(
                    "Conclua o cadastro de recebimentos no Stripe em Configurações > Pagamentos "
                            + "para gerar links de pagamento");
        }
        return account.getStripeAccountId();
    }

    public String startOnboarding(UUID userId) {
        ConnectedAccount account = repository.findByUserId(userId)
                .orElseGet(() -> createAccount(userId));
        return stripeGateway.createAccountOnboardingLink(
                account.getStripeAccountId(), settings.refreshUrl(), settings.returnUrl());
    }

    public String startDashboard(UUID userId) {
        ConnectedAccount account = repository.findByUserId(userId)
                .orElseThrow(() -> new PaymentExceptions.NotFoundException(
                        "Conta de recebimento ainda não cadastrada"));
        if (!account.ready()) {
            throw new PaymentExceptions.ConflictException(
                    "Conclua o cadastro de recebimentos no Stripe em Configurações > Pagamentos "
                            + "para abrir o painel de recebimentos");
        }
        return stripeGateway.createAccountLoginLink(account.getStripeAccountId());
    }

    public void syncFromWebhook(StripeWebhookEvent event) {
        if (event == null || event.connectedAccountId() == null
                || event.connectedAccountId().isBlank()) {
            return;
        }
        Optional<ConnectedAccount> optional = repository.findByStripeAccountId(event.connectedAccountId());
        if (optional.isEmpty()) {
            return;
        }
        ConnectedAccount account = optional.get();
        if (EVENT_ACCOUNT_DEAUTHORIZED.equals(event.eventType())
                || Boolean.TRUE.equals(event.accountDeleted())) {
            account.setChargesEnabled(false);
            account.setPayoutsEnabled(false);
            account.setDetailsSubmitted(false);
            account.setRequirements(List.of());
            account.setDisabledReason("Conta desconectada");
            repository.saveAndFlush(account);
            return;
        }
        if (EVENT_ACCOUNT_UPDATED.equals(event.eventType())) {
            account.setChargesEnabled(Boolean.TRUE.equals(event.accountChargesEnabled()));
            account.setPayoutsEnabled(Boolean.TRUE.equals(event.accountPayoutsEnabled()));
            account.setDetailsSubmitted(Boolean.TRUE.equals(event.accountDetailsSubmitted()));
            account.setRequirements(event.accountRequirementsDue());
            account.setDisabledReason(event.accountDisabledReason());
            if (event.accountCountry() != null) {
                account.setCountry(event.accountCountry());
            }
            if (event.accountEmail() != null) {
                account.setEmail(event.accountEmail());
            }
            repository.saveAndFlush(account);
        }
    }

    private ConnectedAccount createAccount(UUID userId) {
        String email = null;
        try {
            Map<UUID, UserProfile> profiles = usersClient.findProfiles(List.of(userId));
            UserProfile profile = profiles.get(userId);
            if (profile != null) {
                email = profile.email();
            }
        } catch (PaymentExceptions.UsersClientException ignored) {
            // O Stripe permite criar a conta Express sem e-mail; o onboarding coleta os dados.
        }
        StripeAccountState state = stripeGateway.createExpressAccount(new CreateExpressAccountCommand(
                userId.toString(), email, null, settings.country()));
        ConnectedAccount account = new ConnectedAccount();
        account.setUserId(userId);
        account.setStripeAccountId(state.stripeAccountId());
        applyState(account, state);
        return repository.saveAndFlush(account);
    }

    private void refreshBestEffort(ConnectedAccount account) {
        try {
            StripeAccountState state = stripeGateway.retrieveAccount(account.getStripeAccountId());
            if (state == null) {
                return;
            }
            applyState(account, state);
            repository.saveAndFlush(account);
        } catch (RuntimeException ignored) {
            // Mantém o último estado conhecido (webhook/consulta anterior).
        }
    }

    private void applyState(ConnectedAccount account, StripeAccountState state) {
        account.setChargesEnabled(state.chargesEnabled());
        account.setPayoutsEnabled(state.payoutsEnabled());
        account.setDetailsSubmitted(state.detailsSubmitted());
        account.setRequirements(state.requirementsDue());
        account.setDisabledReason(state.disabledReason());
        if (state.country() != null) {
            account.setCountry(state.country());
        }
        if (state.email() != null) {
            account.setEmail(state.email());
        }
    }
}
