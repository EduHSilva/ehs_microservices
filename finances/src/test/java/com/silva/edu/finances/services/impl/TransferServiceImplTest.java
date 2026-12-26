package com.silva.edu.finances.services.impl;

import com.silva.edu.finances.domain.dtos.request.TransferRequest;
import com.silva.edu.finances.domain.dtos.request.UpdateTransferRequest;
import com.silva.edu.finances.domain.dtos.response.TransferResponse;
import com.silva.edu.finances.domain.entities.FinanceAccount;
import com.silva.edu.finances.domain.entities.Transaction;
import com.silva.edu.finances.domain.enums.TransactionEntryType;
import com.silva.edu.finances.domain.enums.TransactionStatus;
import com.silva.edu.finances.infra.exceptions.CustomExceptions;
import com.silva.edu.finances.infra.plan.FinancesPlanGate;
import com.silva.edu.finances.repositories.TransactionRepository;
import com.silva.edu.finances.services.FinanceAccountService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransferServiceImplTest {

    @Mock
    private TransactionRepository transactions;

    @Mock
    private FinanceAccountService accounts;

    @Mock
    private FinancesPlanGate planGate;

    private TransferServiceImpl service;

    private final UUID ownerA = UUID.randomUUID();
    private final UUID ownerB = UUID.randomUUID();
    private final LocalDate date = LocalDate.of(2026, 11, 10);

    @BeforeEach
    void setUp() {
        service = new TransferServiceImpl(transactions, accounts, planGate);
    }

    private FinanceAccount account(String id, String name, String currency, UUID owner) {
        FinanceAccount account = new FinanceAccount();
        account.setId(id);
        account.setName(name);
        account.setCurrency(currency);
        account.setOwnerId(owner);
        return account;
    }

    private Transaction leg(UUID id, String accountId, String title, String value, LocalDate executionDate,
                            boolean income, TransactionStatus status, TransactionEntryType type, UUID transferId) {
        Transaction leg = new Transaction();
        leg.setId(id);
        leg.setAccountId(accountId);
        leg.setUserId(ownerA);
        leg.setTitle(title);
        leg.setValue(new BigDecimal(value));
        leg.setIncome(income);
        leg.setExecutionDate(CreditCardInvoiceCalculator.toDate(executionDate));
        leg.setStatus(status);
        leg.setEntryType(type);
        leg.setTransferId(transferId);
        return leg;
    }

    private TransferRequest request(String from, String to, BigDecimal value, LocalDate date, String title) {
        return new TransferRequest(from, to, value, date, title);
    }

    private void stubSaveAssigningIds() {
        when(transactions.save(any(Transaction.class))).thenAnswer(invocation -> {
            Transaction leg = invocation.getArgument(0);
            if (leg.getId() == null) leg.setId(UUID.randomUUID());
            return leg;
        });
    }

    @Test
    void createChecksPlanOfOriginAccountOwnerAndBlocksBeforeSavingLegs() {
        FinanceAccount from = account(" A ", "Origem", "BRL", ownerA);
        FinanceAccount to = account(" B ", "Destino", "BRL", ownerB);
        when(accounts.requireAccount("A")).thenReturn(from);
        when(accounts.requireAccount("B")).thenReturn(to);
        doThrow(new CustomExceptions.PlanLimitExceededException(
                FinancesPlanGate.FEATURE_TRANSFERS, 0, null, "blocked"))
                .when(planGate).requireTransfer(ownerA);

        assertThatThrownBy(() -> service.create(request(" A ", " B ", BigDecimal.TEN, date, null)))
                .isInstanceOf(CustomExceptions.PlanLimitExceededException.class)
                .hasMessage("blocked");

        verify(planGate).requireTransfer(ownerA);
        verify(planGate, never()).requireTransfer(ownerB);
        verify(transactions, never()).save(any());
    }

    @Test
    void createRejectsInvalidValueAndMissingDate() {
        assertThatThrownBy(() -> service.create(request("A", "B", null, date, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Transfer value must be greater than zero");
        assertThatThrownBy(() -> service.create(request("A", "B", BigDecimal.ZERO, date, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Transfer value must be greater than zero");
        assertThatThrownBy(() -> service.create(request("A", "B", BigDecimal.valueOf(-1), date, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Transfer value must be greater than zero");
        assertThatThrownBy(() -> service.create(request("A", "B", BigDecimal.TEN, null, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Transfer date is required");

        verifyNoInteractions(accounts, transactions);
    }

    @Test
    void createRejectsSameAccountAfterTrimmingIds() {
        FinanceAccount account = account("A", "Conta", "BRL", ownerA);
        when(accounts.requireAccount("A")).thenReturn(account);

        assertThatThrownBy(() -> service.create(request(" A ", "A ", BigDecimal.TEN, date, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Transfer accounts must be different");

        verify(accounts, times(2)).requireAccount("A");
        verify(transactions, never()).save(any());
    }

    @Test
    void createRejectsAccountsNotInBrl() {
        when(accounts.requireAccount("A")).thenReturn(account("A", "Origem", "BRL", ownerA));
        when(accounts.requireAccount("B")).thenReturn(account("B", "Destino", "USD", ownerB));

        assertThatThrownBy(() -> service.create(request("A", "B", BigDecimal.TEN, date, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Transfers are only supported between BRL accounts");

        verify(transactions, never()).save(any());
    }

    @Test
    void createRejectsAccountWithNullCurrency() {
        when(accounts.requireAccount("A")).thenReturn(account("A", "Origem", null, ownerA));
        when(accounts.requireAccount("B")).thenReturn(account("B", "Destino", "BRL", ownerB));

        assertThatThrownBy(() -> service.create(request("A", "B", BigDecimal.TEN, date, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Transfers are only supported between BRL accounts");

        verify(transactions, never()).save(any());
    }

    @Test
    void createPersistsOutgoingAndIncomingLegsWithDefaultTitles() {
        when(accounts.requireAccount("A")).thenReturn(account("A", "Origem", "BRL", ownerA));
        when(accounts.requireAccount("B")).thenReturn(account("B", "Destino", "BRL", ownerB));
        stubSaveAssigningIds();

        TransferResponse response = service.create(request(" A ", " B ", BigDecimal.valueOf(250), date, null));

        ArgumentCaptor<Transaction> captor = ArgumentCaptor.forClass(Transaction.class);
        verify(transactions, times(2)).save(captor.capture());
        Transaction out = captor.getAllValues().get(0);
        Transaction in = captor.getAllValues().get(1);

        assertThat(out.getUserId()).isEqualTo(ownerA);
        assertThat(out.getAccountId()).isEqualTo("A");
        assertThat(out.getTitle()).isEqualTo("Transferência para Destino");
        assertThat(out.getValue()).isEqualByComparingTo(BigDecimal.valueOf(250));
        assertThat(out.isIncome()).isFalse();
        assertThat(out.getCategory()).isNull();
        assertThat(out.getEntryType()).isEqualTo(TransactionEntryType.TRANSFER);
        assertThat(out.getTransferId()).isNotNull();
        assertThat(out.getExecutionDate()).isEqualTo(CreditCardInvoiceCalculator.toDate(date));
        assertThat(out.getStatus()).isEqualTo(TransactionStatus.OK);
        assertThat(out.getId()).isNotNull();

        assertThat(in.getUserId()).isEqualTo(ownerB);
        assertThat(in.getAccountId()).isEqualTo("B");
        assertThat(in.getTitle()).isEqualTo("Transferência de Origem");
        assertThat(in.getValue()).isEqualByComparingTo(BigDecimal.valueOf(250));
        assertThat(in.isIncome()).isTrue();
        assertThat(in.getCategory()).isNull();
        assertThat(in.getEntryType()).isEqualTo(TransactionEntryType.TRANSFER);
        assertThat(in.getTransferId()).isEqualTo(out.getTransferId());
        assertThat(in.getExecutionDate()).isEqualTo(CreditCardInvoiceCalculator.toDate(date));
        assertThat(in.getStatus()).isEqualTo(TransactionStatus.OK);
        assertThat(in.getId()).isNotNull().isNotEqualTo(out.getId());

        assertThat(response.transferId()).isEqualTo(out.getTransferId());
        assertThat(response.fromAccountId()).isEqualTo("A");
        assertThat(response.toAccountId()).isEqualTo("B");
        assertThat(response.value()).isEqualByComparingTo(BigDecimal.valueOf(250));
        assertThat(response.date()).isEqualTo(date);
        assertThat(response.title()).isEqualTo("Transferência para Destino");
        assertThat(response.status()).isEqualTo("OK");
        assertThat(response.outTransactionId()).isEqualTo(out.getId());
        assertThat(response.inTransactionId()).isEqualTo(in.getId());
    }

    @Test
    void createUsesTrimmedCustomTitleForBothLegs() {
        when(accounts.requireAccount("A")).thenReturn(account("A", "Origem", "BRL", ownerA));
        when(accounts.requireAccount("B")).thenReturn(account("B", "Destino", "BRL", ownerB));
        stubSaveAssigningIds();

        TransferResponse response = service.create(request("A", "B", BigDecimal.TEN, date, "  Pagamento aluguel  "));

        ArgumentCaptor<Transaction> captor = ArgumentCaptor.forClass(Transaction.class);
        verify(transactions, times(2)).save(captor.capture());
        assertThat(captor.getAllValues()).allSatisfy(leg ->
                assertThat(leg.getTitle()).isEqualTo("Pagamento aluguel"));
        assertThat(response.title()).isEqualTo("Pagamento aluguel");
        assertThat(response.date()).isEqualTo(date);
    }

    @Test
    void updateRejectsInvalidValueAndDate() {
        UUID transferId = UUID.randomUUID();
        assertThatThrownBy(() -> service.update(transferId, new UpdateTransferRequest(null, date, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Transfer value must be greater than zero");
        assertThatThrownBy(() -> service.update(transferId, new UpdateTransferRequest(BigDecimal.ZERO, date, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Transfer value must be greater than zero");
        assertThatThrownBy(() -> service.update(transferId, new UpdateTransferRequest(BigDecimal.valueOf(-5), date, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Transfer value must be greater than zero");
        assertThatThrownBy(() -> service.update(transferId, new UpdateTransferRequest(BigDecimal.TEN, null, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Transfer date is required");

        verifyNoInteractions(accounts, transactions);
    }

    @Test
    void updateRejectsMissingOrMalformedLegs() {
        UUID transferId = UUID.randomUUID();
        UUID outId = UUID.randomUUID();
        UUID inId = UUID.randomUUID();
        UpdateTransferRequest request = new UpdateTransferRequest(BigDecimal.TEN, date, null);

        when(transactions.findByTransferId(transferId)).thenReturn(List.of());
        assertThatThrownBy(() -> service.update(transferId, request))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("Transfer não encontrado: " + transferId);

        Transaction normal = leg(outId, "A", "Saída", "100", date, false, TransactionStatus.OK,
                TransactionEntryType.NORMAL, transferId);
        Transaction incoming = leg(inId, "B", "Entrada", "100", date, true, TransactionStatus.OK,
                TransactionEntryType.TRANSFER, transferId);
        when(transactions.findByTransferId(transferId)).thenReturn(List.of(normal, incoming));
        assertThatThrownBy(() -> service.update(transferId, request))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("Transfer não encontrado: " + transferId);

        Transaction pending = leg(outId, "A", "Saída", "100", date, false, TransactionStatus.PENDING,
                TransactionEntryType.TRANSFER, transferId);
        when(transactions.findByTransferId(transferId)).thenReturn(List.of(pending, incoming));
        assertThatThrownBy(() -> service.update(transferId, request))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("Transfer não encontrado: " + transferId);

        verifyNoInteractions(accounts);
        verify(transactions, never()).save(any());
    }

    @Test
    void updateRejectsLegsWithoutAccess() {
        UUID transferId = UUID.randomUUID();
        Transaction out = leg(UUID.randomUUID(), "A", "Saída", "100", date, false, TransactionStatus.OK,
                TransactionEntryType.TRANSFER, transferId);
        Transaction in = leg(UUID.randomUUID(), "B", "Entrada", "100", date, true, TransactionStatus.OK,
                TransactionEntryType.TRANSFER, transferId);
        when(transactions.findByTransferId(transferId)).thenReturn(List.of(out, in));
        doThrow(new CustomExceptions.ForbiddenException("No access")).when(accounts).requireAccess("A");

        assertThatThrownBy(() -> service.update(transferId, new UpdateTransferRequest(BigDecimal.TEN, date, null)))
                .isInstanceOf(CustomExceptions.ForbiddenException.class)
                .hasMessage("No access");

        verify(transactions, never()).save(any());
    }

    @Test
    void updateRejectsMalformedLegDirections() {
        UUID transferId = UUID.randomUUID();
        Transaction incomingOne = leg(UUID.randomUUID(), "A", "Entrada 1", "100", date, true,
                TransactionStatus.OK, TransactionEntryType.TRANSFER, transferId);
        Transaction incomingTwo = leg(UUID.randomUUID(), "B", "Entrada 2", "100", date, true,
                TransactionStatus.OK, TransactionEntryType.TRANSFER, transferId);
        when(transactions.findByTransferId(transferId)).thenReturn(List.of(incomingOne, incomingTwo));

        assertThatThrownBy(() -> service.update(transferId, new UpdateTransferRequest(BigDecimal.TEN, date, null)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Transfer without outgoing leg");

        Transaction outgoingOne = leg(UUID.randomUUID(), "A", "Saída 1", "100", date, false,
                TransactionStatus.OK, TransactionEntryType.TRANSFER, transferId);
        Transaction outgoingTwo = leg(UUID.randomUUID(), "B", "Saída 2", "100", date, false,
                TransactionStatus.OK, TransactionEntryType.TRANSFER, transferId);
        when(transactions.findByTransferId(transferId)).thenReturn(List.of(outgoingOne, outgoingTwo));

        assertThatThrownBy(() -> service.update(transferId, new UpdateTransferRequest(BigDecimal.TEN, date, null)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Transfer without incoming leg");

        verify(transactions, never()).save(any());
    }

    @Test
    void updateChangesValueDateAndTitleOnBothLegs() {
        UUID transferId = UUID.randomUUID();
        UUID outId = UUID.randomUUID();
        UUID inId = UUID.randomUUID();
        Transaction out = leg(outId, "A", "Saída antiga", "100", LocalDate.of(2026, 11, 1), false,
                TransactionStatus.OK, TransactionEntryType.TRANSFER, transferId);
        Transaction in = leg(inId, "B", "Entrada antiga", "100", LocalDate.of(2026, 11, 1), true,
                TransactionStatus.OK, TransactionEntryType.TRANSFER, transferId);
        when(transactions.findByTransferId(transferId)).thenReturn(List.of(out, in));
        when(transactions.save(any(Transaction.class))).thenAnswer(invocation -> invocation.getArgument(0));
        LocalDate newDate = LocalDate.of(2026, 11, 15);

        TransferResponse response = service.update(transferId,
                new UpdateTransferRequest(BigDecimal.valueOf(300), newDate, "  Novo título  "));

        verify(accounts).requireAccess("A");
        verify(accounts).requireAccess("B");
        verifyNoInteractions(planGate);
        verify(transactions).save(out);
        verify(transactions).save(in);
        assertThat(out.getValue()).isEqualByComparingTo(BigDecimal.valueOf(300));
        assertThat(in.getValue()).isEqualByComparingTo(BigDecimal.valueOf(300));
        assertThat(out.getExecutionDate()).isEqualTo(CreditCardInvoiceCalculator.toDate(newDate));
        assertThat(in.getExecutionDate()).isEqualTo(CreditCardInvoiceCalculator.toDate(newDate));
        assertThat(out.getTitle()).isEqualTo("Novo título");
        assertThat(in.getTitle()).isEqualTo("Novo título");
        assertThat(out.isIncome()).isFalse();
        assertThat(in.isIncome()).isTrue();
        assertThat(response.transferId()).isEqualTo(transferId);
        assertThat(response.fromAccountId()).isEqualTo("A");
        assertThat(response.toAccountId()).isEqualTo("B");
        assertThat(response.value()).isEqualByComparingTo(BigDecimal.valueOf(300));
        assertThat(response.date()).isEqualTo(newDate);
        assertThat(response.title()).isEqualTo("Novo título");
        assertThat(response.status()).isEqualTo("OK");
        assertThat(response.outTransactionId()).isEqualTo(outId);
        assertThat(response.inTransactionId()).isEqualTo(inId);
    }

    @Test
    void updateKeepsTitlesWhenRequestTitleIsNullOrBlank() {
        UUID transferId = UUID.randomUUID();
        Transaction out = leg(UUID.randomUUID(), "A", "Saída original", "100", LocalDate.of(2026, 11, 1), false,
                TransactionStatus.OK, TransactionEntryType.TRANSFER, transferId);
        Transaction in = leg(UUID.randomUUID(), "B", "Entrada original", "100", LocalDate.of(2026, 11, 1), true,
                TransactionStatus.OK, TransactionEntryType.TRANSFER, transferId);
        when(transactions.findByTransferId(transferId)).thenReturn(List.of(out, in));
        when(transactions.save(any(Transaction.class))).thenAnswer(invocation -> invocation.getArgument(0));

        TransferResponse first = service.update(transferId,
                new UpdateTransferRequest(BigDecimal.valueOf(150), date, null));
        TransferResponse second = service.update(transferId,
                new UpdateTransferRequest(BigDecimal.valueOf(200), date, "   "));

        assertThat(out.getTitle()).isEqualTo("Saída original");
        assertThat(in.getTitle()).isEqualTo("Entrada original");
        assertThat(first.title()).isEqualTo("Saída original");
        assertThat(second.title()).isEqualTo("Saída original");
        assertThat(second.value()).isEqualByComparingTo(BigDecimal.valueOf(200));
        verify(transactions, times(4)).save(any(Transaction.class));
    }

    @Test
    void deleteRemovesBothLegs() {
        UUID transferId = UUID.randomUUID();
        Transaction out = leg(UUID.randomUUID(), "A", "Saída", "100", date, false, TransactionStatus.OK,
                TransactionEntryType.TRANSFER, transferId);
        Transaction in = leg(UUID.randomUUID(), "B", "Entrada", "100", date, true, TransactionStatus.OK,
                TransactionEntryType.TRANSFER, transferId);
        when(transactions.findByTransferId(transferId)).thenReturn(List.of(out, in));

        service.delete(transferId);

        verify(accounts).requireAccess("A");
        verify(accounts).requireAccess("B");
        verify(transactions).delete(out);
        verify(transactions).delete(in);
    }

    @Test
    void deleteRejectsUnknownTransfer() {
        UUID transferId = UUID.randomUUID();
        when(transactions.findByTransferId(transferId)).thenReturn(List.of());

        assertThatThrownBy(() -> service.delete(transferId))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("Transfer não encontrado: " + transferId);

        verify(transactions, never()).delete(any());
    }

    @Test
    void findReturnsTransferResponseAfterValidatingAccess() {
        UUID transferId = UUID.randomUUID();
        UUID outId = UUID.randomUUID();
        UUID inId = UUID.randomUUID();
        Transaction out = leg(outId, "A", "Transferência para Destino", "250", date, false,
                TransactionStatus.OK, TransactionEntryType.TRANSFER, transferId);
        Transaction in = leg(inId, "B", "Transferência de Origem", "250", date, true,
                TransactionStatus.OK, TransactionEntryType.TRANSFER, transferId);
        when(transactions.findByTransferId(transferId)).thenReturn(List.of(in, out));

        TransferResponse response = service.find(transferId);

        verify(accounts).requireAccess("A");
        verify(accounts).requireAccess("B");
        assertThat(response.transferId()).isEqualTo(transferId);
        assertThat(response.fromAccountId()).isEqualTo("A");
        assertThat(response.toAccountId()).isEqualTo("B");
        assertThat(response.value()).isEqualByComparingTo(BigDecimal.valueOf(250));
        assertThat(response.date()).isEqualTo(date);
        assertThat(response.title()).isEqualTo("Transferência para Destino");
        assertThat(response.status()).isEqualTo("OK");
        assertThat(response.outTransactionId()).isEqualTo(outId);
        assertThat(response.inTransactionId()).isEqualTo(inId);
    }

    @Test
    void findRejectsUnknownTransfer() {
        UUID transferId = UUID.randomUUID();
        when(transactions.findByTransferId(transferId)).thenReturn(List.of());

        assertThatThrownBy(() -> service.find(transferId))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("Transfer não encontrado: " + transferId);

        verifyNoInteractions(accounts);
    }

    @Test
    void findRejectsTransferWithoutIncomingLeg() {
        UUID transferId = UUID.randomUUID();
        Transaction out = leg(UUID.randomUUID(), "A", "Saída", "100", date, false, TransactionStatus.OK,
                TransactionEntryType.TRANSFER, transferId);
        Transaction otherOut = leg(UUID.randomUUID(), "B", "Saída 2", "100", date, false, TransactionStatus.OK,
                TransactionEntryType.TRANSFER, transferId);
        when(transactions.findByTransferId(transferId)).thenReturn(List.of(out, otherOut));

        assertThatThrownBy(() -> service.find(transferId))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Transfer without incoming leg");
    }

    @Test
    void findRejectsTransferWithSingleLeg() {
        UUID transferId = UUID.randomUUID();
        Transaction out = leg(UUID.randomUUID(), "A", "Saída", "100", date, false, TransactionStatus.OK,
                TransactionEntryType.TRANSFER, transferId);
        when(transactions.findByTransferId(transferId)).thenReturn(List.of(out));

        assertThatThrownBy(() -> service.find(transferId))
                .isInstanceOf(CustomExceptions.EntityNotFoundException.class)
                .hasMessage("Transfer não encontrado: " + transferId);

        verifyNoInteractions(accounts);
    }

    @Test
    void dateResponseUsesUtcCalendarDay() {
        when(accounts.requireAccount("A")).thenReturn(account("A", "Origem", "BRL", ownerA));
        when(accounts.requireAccount("B")).thenReturn(account("B", "Destino", "BRL", ownerB));
        stubSaveAssigningIds();
        LocalDate firstDay = LocalDate.of(2026, 1, 1);

        TransferResponse response = service.create(request("A", "B", BigDecimal.TEN, firstDay, null));

        assertThat(response.date()).isEqualTo(firstDay);
        assertThat(response.date().atStartOfDay(ZoneOffset.UTC).toLocalDate()).isEqualTo(firstDay);
    }
}
