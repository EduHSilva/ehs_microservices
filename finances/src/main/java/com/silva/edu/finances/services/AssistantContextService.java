package com.silva.edu.finances.services;

import com.silva.edu.finances.domain.DashboardHorizon;
import com.silva.edu.finances.domain.dtos.response.AssistantSnapshotResponse;
import com.silva.edu.finances.domain.dtos.response.AssistantTransactionsResponse;
import com.silva.edu.finances.domain.dtos.response.CreditCardResponse;
import com.silva.edu.finances.domain.dtos.response.DashboardPendingResponse;
import com.silva.edu.finances.domain.dtos.response.DashboardReportResponse;
import com.silva.edu.finances.domain.dtos.response.DashboardSummaryResponse;
import com.silva.edu.finances.domain.dtos.response.FinanceAccountResponse;
import com.silva.edu.finances.domain.dtos.response.MonthlyGoalResponse;
import com.silva.edu.finances.domain.dtos.response.MonthlyGoalSummaryResponse;
import com.silva.edu.finances.domain.dtos.response.TransactionResponseDTO;
import com.silva.edu.finances.domain.entities.Transaction;
import com.silva.edu.finances.domain.enums.TransactionStatus;
import com.silva.edu.finances.repositories.TransactionRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Monta o contexto somente leitura consumido pelo serviço {@code assistant}.
 * Não existe nenhum caminho de escrita aqui: apenas consultas já usadas pelo
 * dashboard, metas e cartões, todas limitadas pela conta informada.
 */
@Service
public class AssistantContextService {

    private static final ZoneOffset UTC = ZoneOffset.UTC;
    private static final int SNAPSHOT_TRANSACTIONS = 40;
    private static final int MAX_FETCHED_TRANSACTIONS = 500;
    private static final int MAX_TRANSACTIONS_LIMIT = 100;
    private static final int SNAPSHOT_REPORT_MONTHS = 3;
    private static final int DEFAULT_SUMMARY_HORIZON = 30;
    private static final int PENDING_HORIZON_DAYS = 15;

    private final FinanceAccountService accounts;
    private final DashboardService dashboard;
    private final MonthlyGoalService goals;
    private final CreditCardService cards;
    private final TransactionRepository transactions;

    public AssistantContextService(FinanceAccountService accounts, DashboardService dashboard,
                                   MonthlyGoalService goals, CreditCardService cards,
                                   TransactionRepository transactions) {
        this.accounts = accounts;
        this.dashboard = dashboard;
        this.goals = goals;
        this.cards = cards;
        this.transactions = transactions;
    }

    public AssistantSnapshotResponse snapshot(String accountId, String month) {
        accounts.requireAccess(accountId);
        LocalDate today = LocalDate.now(UTC);
        YearMonth current = YearMonth.from(today);
        YearMonth selected = parseMonth(month == null || month.isBlank() ? current.toString() : month);
        int horizon = selected.isBefore(current)
                ? DEFAULT_SUMMARY_HORIZON
                : Math.max(1, Math.min(DashboardHorizon.daysUntilEndOfMonth(selected.toString(), today), 45));

        DashboardSummaryResponse summary = dashboard.summary(accountId, horizon);
        DashboardReportResponse reports = dashboard.reports(accountId, SNAPSHOT_REPORT_MONTHS);
        DashboardPendingResponse pending = dashboard.pending(accountId, PENDING_HORIZON_DAYS);
        AssistantTransactionsResponse period = loadTransactions(
                accountId, selected.atDay(1), selected.atEndOfMonth(), null, SNAPSHOT_TRANSACTIONS);

        return new AssistantSnapshotResponse(
                Instant.now(),
                selected.toString(),
                account(accounts.get(accountId)),
                cash(summary.cash()),
                summary.investments() == null ? null : new AssistantSnapshotResponse.Investments(
                        summary.investments().total(), summary.investments().monthContributions(),
                        summary.investments().monthWithdrawals(), summary.investments().monthNet(),
                        summary.investments().projectedClosingBalance()),
                summary.netWorth() == null ? null : new AssistantSnapshotResponse.NetWorth(
                        summary.netWorth().current(), summary.netWorth().projected()),
                summary.livingCost() == null ? null : new AssistantSnapshotResponse.LivingCost(
                        summary.livingCost().monthlyAverage(), summary.livingCost().months(),
                        summary.livingCost().total()),
                topCategories(summary.topCategories()),
                pendingItems(pending),
                monthFlows(reports),
                totals(reports),
                goalSummaries(accountId, current),
                cardList(cards.list(accountId)),
                period.items());
    }

    public AssistantTransactionsResponse transactions(String accountId, LocalDate from, LocalDate to,
                                                      String category, int limit) {
        accounts.requireAccess(accountId);
        return loadTransactions(accountId, from, to, category, limit);
    }

    public DashboardReportResponse reports(String accountId, int months) {
        accounts.requireAccess(accountId);
        return dashboard.reports(accountId, months);
    }

    private AssistantTransactionsResponse loadTransactions(String accountId, LocalDate from, LocalDate to,
                                                           String category, int limit) {
        if (from == null || to == null) throw new IllegalArgumentException("from and to are required");
        if (to.isBefore(from)) throw new IllegalArgumentException("to must not be before from");
        if (from.plusDays(366).isBefore(to)) throw new IllegalArgumentException("Period is too long (max 366 days)");
        int cappedLimit = Math.max(1, Math.min(limit, MAX_TRANSACTIONS_LIMIT));

        Date start = Date.from(from.atStartOfDay(UTC).toInstant());
        Date end = Date.from(to.plusDays(1).atStartOfDay(UTC).toInstant().minusMillis(1));
        List<Transaction> fetched = transactions.findAllByAccountIdAndExecutionDateBetween(
                accountId, start, end,
                PageRequest.of(0, MAX_FETCHED_TRANSACTIONS, Sort.by(Sort.Direction.DESC, "executionDate")))
                .getContent();

        String normalizedCategory = category == null || category.isBlank()
                ? null : category.trim().toLowerCase(Locale.ROOT);
        BigDecimal income = BigDecimal.ZERO;
        BigDecimal expenses = BigDecimal.ZERO;
        int count = 0;
        List<AssistantSnapshotResponse.TransactionLine> items = new ArrayList<>();
        for (Transaction transaction : fetched) {
            TransactionResponseDTO dto = new TransactionResponseDTO(transaction);
            if (normalizedCategory != null) {
                String title = dto.getCategory() == null ? "" : dto.getCategory().toLowerCase(Locale.ROOT);
                if (!title.contains(normalizedCategory)) continue;
            }
            count++;
            if (isConfirmedCompetence(dto)) {
                BigDecimal value = dto.getValue() == null ? BigDecimal.ZERO : dto.getValue();
                if (dto.isIncome()) income = income.add(value);
                else expenses = expenses.add(value);
            }
            if (items.size() < cappedLimit) items.add(line(dto));
        }
        return new AssistantTransactionsResponse(accountId, from, to, income, expenses,
                income.subtract(expenses), count, items);
    }

    private static boolean isConfirmedCompetence(TransactionResponseDTO dto) {
        boolean confirmed = dto.getStatus() == TransactionStatus.OK;
        boolean competence = "NORMAL".equals(dto.getEntryType()) || "CARD".equals(dto.getEntryType());
        return confirmed && competence;
    }

    private static AssistantSnapshotResponse.TransactionLine line(TransactionResponseDTO dto) {
        LocalDate date = dto.getExecutionDate() == null ? null
                : dto.getExecutionDate().toInstant().atZone(UTC).toLocalDate();
        return new AssistantSnapshotResponse.TransactionLine(date, dto.getTitle(), dto.getValue(),
                dto.isIncome(), dto.getCategory(),
                dto.getStatus() == null ? null : dto.getStatus().name(), dto.getEntryType(),
                dto.getCreditCardName());
    }

    private static AssistantSnapshotResponse.Account account(FinanceAccountResponse account) {
        return new AssistantSnapshotResponse.Account(account.id(), account.name(),
                account.type() == null ? null : account.type().name(), account.currency(),
                account.role(), account.balance());
    }

    private static AssistantSnapshotResponse.Cash cash(DashboardSummaryResponse.Cash cash) {
        if (cash == null) return null;
        return new AssistantSnapshotResponse.Cash(cash.currentBalance(), cash.monthIncome(),
                cash.monthExpenses(), cash.monthNet(), cash.projectedClosingBalance());
    }

    private static List<AssistantSnapshotResponse.CategoryShare> topCategories(
            List<DashboardSummaryResponse.CategoryShare> shares) {
        if (shares == null) return List.of();
        return shares.stream()
                .map(share -> new AssistantSnapshotResponse.CategoryShare(
                        share.title(), share.amount(), share.share()))
                .toList();
    }

    private static List<AssistantSnapshotResponse.PendingItem> pendingItems(DashboardPendingResponse response) {
        if (response == null || response.items() == null) return List.of();
        return response.items().stream()
                .map(item -> new AssistantSnapshotResponse.PendingItem(item.kind(), item.title(),
                        item.amount(), item.income(), item.date(), item.status()))
                .toList();
    }

    private static List<AssistantSnapshotResponse.MonthFlow> monthFlows(DashboardReportResponse response) {
        if (response == null || response.monthly() == null) return List.of();
        return response.monthly().stream()
                .map(month -> new AssistantSnapshotResponse.MonthFlow(month.month(), month.income(),
                        month.expenses(), month.net(), month.essential(), month.recreation(),
                        month.investments()))
                .toList();
    }

    private static AssistantSnapshotResponse.Totals totals(DashboardReportResponse response) {
        if (response == null || response.totals() == null) return null;
        DashboardReportResponse.Totals totals = response.totals();
        return new AssistantSnapshotResponse.Totals(totals.income(), totals.expenses(), totals.net(),
                totals.savingsRate(), totals.investments());
    }

    private List<AssistantSnapshotResponse.GoalSummary> goalSummaries(String accountId, YearMonth month) {
        List<MonthlyGoalResponse> list = goals.list(accountId, month.toString(), 0, 10).getContent();
        List<AssistantSnapshotResponse.GoalSummary> result = new ArrayList<>();
        for (MonthlyGoalResponse goal : list) {
            if (!goal.active() || goal.id() == null) continue;
            try {
                MonthlyGoalSummaryResponse summary = goals.summary(goal.id(), month.toString());
                if (summary == null) continue;
                result.add(new AssistantSnapshotResponse.GoalSummary(summary.title(), summary.periodMonth(),
                        summary.expected(), summary.realized(), summary.progress(), summary.objective(),
                        summary.saved(), summary.objectiveProgress()));
            } catch (IllegalArgumentException ignored) {
                // Meta que não se aplica ao mês corrente fica de fora do contexto.
            }
        }
        return result;
    }

    private static List<AssistantSnapshotResponse.Card> cardList(List<CreditCardResponse> cards) {
        if (cards == null) return List.of();
        return cards.stream()
                .map(card -> new AssistantSnapshotResponse.Card(card.name(), card.cardLimit(),
                        card.openInvoiceTotal(), card.closingDay(), card.dueDay(), card.status()))
                .toList();
    }

    private static YearMonth parseMonth(String month) {
        try {
            return YearMonth.parse(month);
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("Month must be in the YYYY-MM format");
        }
    }
}
