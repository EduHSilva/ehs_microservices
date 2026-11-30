package com.silva.edu.finances.services.impl;

import com.silva.edu.finances.domain.dtos.response.DashboardPendingResponse;
import com.silva.edu.finances.domain.dtos.response.DashboardReportResponse;
import com.silva.edu.finances.domain.dtos.response.DashboardSummaryResponse;
import com.silva.edu.finances.domain.dtos.response.InvestmentSummaryResponse;
import com.silva.edu.finances.domain.entities.CreditCard;
import com.silva.edu.finances.domain.entities.Recurrence;
import com.silva.edu.finances.domain.enums.CardStatus;
import com.silva.edu.finances.domain.enums.CategoryClassification;
import com.silva.edu.finances.domain.enums.RecurrenceStatus;
import com.silva.edu.finances.domain.enums.TransactionStatus;
import com.silva.edu.finances.repositories.CreditCardRepository;
import com.silva.edu.finances.repositories.GoalContributionRepository;
import com.silva.edu.finances.repositories.MonthlyGoalRepository;
import com.silva.edu.finances.repositories.RecurrenceRepository;
import com.silva.edu.finances.repositories.TransactionRepository;
import com.silva.edu.finances.services.CashflowProjectionService;
import com.silva.edu.finances.services.CategoryService;
import com.silva.edu.finances.services.DashboardService;
import com.silva.edu.finances.services.FinanceAccountService;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class DashboardServiceImpl implements DashboardService {
    private static final ZoneOffset UTC = ZoneOffset.UTC;
    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final int LIVING_COST_MONTHS = 6;
    private static final int LIVING_COST_MIN_MONTHS = 3;
    private static final int INVESTMENT_AVERAGE_MONTHS = 3;
    private static final int TOP_CATEGORIES = 5;
    private static final int REPORT_CATEGORIES = 8;
    private static final int REPORT_MIN_MONTHS = 3;
    private static final int REPORT_MAX_MONTHS = 12;
    private static final java.time.format.DateTimeFormatter MM_YYYY = java.time.format.DateTimeFormatter.ofPattern("MM/yyyy");

    private final FinanceAccountService accounts;
    private final TransactionRepository transactions;
    private final RecurrenceRepository recurrences;
    private final CategoryService categories;
    private final RecurrenceMaterializer materializer;
    private final CashflowProjectionService projections;
    private final MonthlyGoalRepository goals;
    private final GoalContributionRepository contributions;
    private final CreditCardRepository cards;
    private final CreditCardInvoiceService invoices;

    public DashboardServiceImpl(FinanceAccountService accounts, TransactionRepository transactions,
                                RecurrenceRepository recurrences, CategoryService categories,
                                RecurrenceMaterializer materializer, CashflowProjectionService projections,
                                MonthlyGoalRepository goals, GoalContributionRepository contributions,
                                CreditCardRepository cards, CreditCardInvoiceService invoices) {
        this.accounts = accounts;
        this.transactions = transactions;
        this.recurrences = recurrences;
        this.categories = categories;
        this.materializer = materializer;
        this.projections = projections;
        this.goals = goals;
        this.contributions = contributions;
        this.cards = cards;
        this.invoices = invoices;
    }

    @Override
    @Transactional
    public DashboardPendingResponse pending(String accountId, int horizonDays) {
        accounts.requireAccess(accountId);
        materializer.materialize(accountId);
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        LocalDate end = today.plusDays(horizonDays);
        Date to = Date.from(end.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant());

        List<DashboardPendingResponse.Item> items = new ArrayList<>();
        for (var transaction : transactions.findAllByAccountIdAndStatusAndExecutionDateLessThanEqualOrderByExecutionDateAsc(
                accountId, TransactionStatus.PENDING, to)) {
            LocalDate date = transaction.getExecutionDate().toInstant().atZone(ZoneOffset.UTC).toLocalDate();
            items.add(new DashboardPendingResponse.Item(transaction.getId(), "TRANSACTION", transaction.getTitle(),
                    transaction.getValue(), transaction.isIncome(), date, transaction.getStatus().name()));
        }
        for (Recurrence recurrence : recurrences.findAllByAccountIdAndStatus(accountId, RecurrenceStatus.PENDING)) {
            LocalDate date = nextDate(today, recurrence.getDay());
            if (date.isAfter(end)) continue;
            items.add(new DashboardPendingResponse.Item(recurrence.getId(), "RECURRENCE", recurrence.getTitle(),
                    recurrence.getValue(), recurrence.isIncome(), date, recurrence.getStatus().name()));
        }
        UUID owner = accounts.ownerOf(accountId);
        // Faturas abertas/atrasadas: data = max(vencimento, hoje) para não esconder atrasadas.
        for (CreditCard card : cards.findAllByAccountIdAndStatus(accountId, CardStatus.ACTIVE)) {
            for (CreditCardInvoiceService.Invoice invoice : invoices.openInvoices(card, owner, today)) {
                LocalDate date = invoice.dueDate().isBefore(today) ? today : invoice.dueDate();
                if (date.isAfter(end)) continue;
                items.add(new DashboardPendingResponse.Item(card.getId(), "INVOICE",
                        "Fatura " + card.getName() + " " + MM_YYYY.format(invoice.dueDate()), invoice.remaining(),
                        false, date, invoice.status().name()));
            }
        }
        // Transferências futuras agendadas (pernas TRANSFER OK dentro da janela).
        for (var leg : transactions.findTransfersBetween(accountId,
                Date.from(today.plusDays(1).atStartOfDay(UTC).toInstant()), to)) {
            if (leg.getStatus() != TransactionStatus.OK || leg.getTransferId() == null) continue;
            LocalDate date = leg.getExecutionDate().toInstant().atZone(UTC).toLocalDate();
            items.add(new DashboardPendingResponse.Item(leg.getTransferId(), "TRANSFER", leg.getTitle(),
                    leg.getValue(), leg.isIncome(), date, leg.getStatus().name()));
        }
        items.sort(Comparator.comparing(DashboardPendingResponse.Item::date)
                .thenComparing(DashboardPendingResponse.Item::title, String.CASE_INSENSITIVE_ORDER));
        return new DashboardPendingResponse(accountId, horizonDays, items);
    }

    @Override
    @Transactional
    public InvestmentSummaryResponse investments(String accountId) {
        accounts.requireAccess(accountId);
        var account = accounts.get(accountId);
        UUID owner = accounts.ownerOf(accountId);
        categories.ensureInvestmentCategory(owner);
        // "Até hoje" = fim do dia para incluir aportes lançados para hoje.
        Date todayEnd = atStartOfDay(LocalDate.now(UTC).plusDays(1));
        BigDecimal contributions = BigDecimal.ZERO;
        BigDecimal withdrawals = BigDecimal.ZERO;
        for (Object[] row : transactions.sumByClassification(owner, accountId,
                CategoryClassification.INVESTMENT, todayEnd)) {
            BigDecimal total = (BigDecimal) row[1];
            if (Boolean.TRUE.equals(row[0])) withdrawals = total;
            else contributions = total;
        }
        return new InvestmentSummaryResponse(accountId, contributions, withdrawals,
                contributions.subtract(withdrawals), account.currency());
    }

    @Override
    @Transactional(readOnly = true)
    public DashboardSummaryResponse summary(String accountId, int horizonDays) {
        accounts.requireAccess(accountId);
        UUID owner = accounts.ownerOf(accountId);
        LocalDate today = LocalDate.now(UTC);
        YearMonth month = YearMonth.from(today);
        Date monthStart = atStartOfDay(month.atDay(1));
        Date monthToDateEnd = atStartOfDay(today.plusDays(1));
        var projection = projections.project(accountId, horizonDays);

        BigDecimal monthIncome = ZERO;
        BigDecimal monthExpenses = ZERO;
        for (Object[] row : transactions.sumByIncomeBetween(owner, accountId, monthStart, monthToDateEnd)) {
            BigDecimal total = (BigDecimal) row[1];
            if (Boolean.TRUE.equals(row[0])) monthIncome = total;
            else monthExpenses = total;
        }

        BigDecimal monthContributions = ZERO;
        BigDecimal monthWithdrawals = ZERO;
        for (Object[] row : transactions.sumByClassificationBetween(owner, accountId,
                CategoryClassification.INVESTMENT, monthStart, monthToDateEnd)) {
            BigDecimal total = (BigDecimal) row[1];
            if (Boolean.TRUE.equals(row[0])) monthWithdrawals = total;
            else monthContributions = total;
        }
        // Investimento não é consumo: aporte fica no bloco de investimentos e o resgate
        // não infla a receita. O resultado do mês olha só o que entrou e saiu do bolso.
        monthIncome = monthIncome.subtract(monthWithdrawals);
        monthExpenses = monthExpenses.subtract(monthContributions);
        BigDecimal monthNet = monthIncome.subtract(monthExpenses);

        BigDecimal investmentBalance = ZERO;
        for (Object[] row : transactions.sumByClassification(owner, accountId,
                CategoryClassification.INVESTMENT, monthToDateEnd)) {
            BigDecimal total = (BigDecimal) row[1];
            investmentBalance = Boolean.TRUE.equals(row[0])
                    ? investmentBalance.subtract(total) : investmentBalance.add(total);
        }
        BigDecimal initialBalances = nz(goals.sumInitialBalances(owner, accountId));
        BigDecimal adjustments = nz(contributions.sumAdjustments(owner, accountId, today.plusDays(1)));
        BigDecimal investmentTotal = investmentBalance.add(initialBalances).add(adjustments);

        Date averageStart = atStartOfDay(month.minusMonths(INVESTMENT_AVERAGE_MONTHS).atDay(1));
        BigDecimal averageNet = ZERO;
        for (Object[] row : transactions.sumByClassificationBetween(owner, accountId,
                CategoryClassification.INVESTMENT, averageStart, monthStart)) {
            BigDecimal total = (BigDecimal) row[1];
            averageNet = Boolean.TRUE.equals(row[0])
                    ? averageNet.subtract(total) : averageNet.add(total);
        }
        int investmentAverageMonths = transactions.monthsWithClassificationBetween(owner, accountId,
                CategoryClassification.INVESTMENT, averageStart, monthStart).size();
        BigDecimal monthlyInvestmentNet = perMonthAverage(averageNet, investmentAverageMonths, 4);
        BigDecimal monthsRemaining = BigDecimal.valueOf(horizonDays)
                .divide(BigDecimal.valueOf(30), 4, RoundingMode.HALF_UP);
        BigDecimal investmentProjection = investmentTotal
                .add(monthlyInvestmentNet.multiply(monthsRemaining))
                .setScale(2, RoundingMode.HALF_UP);
        if (investmentProjection.signum() < 0) investmentProjection = ZERO.setScale(2, RoundingMode.HALF_UP);

        Date livingCostStart = atStartOfDay(month.minusMonths(LIVING_COST_MONTHS).atDay(1));
        BigDecimal essentialExpenses = ZERO;
        for (Object[] row : transactions.sumByClassificationBetween(owner, accountId,
                CategoryClassification.ESSENTIAL, livingCostStart, monthStart)) {
            if (!Boolean.TRUE.equals(row[0])) essentialExpenses = (BigDecimal) row[1];
        }
        int livingCostMonths = transactions.monthsWithClassificationBetween(owner, accountId,
                CategoryClassification.ESSENTIAL, livingCostStart, monthStart).size();
        BigDecimal livingCost = livingCostAverage(essentialExpenses, livingCostMonths);

        DashboardSummaryResponse.Reserve reserve = null;
        var reserveGoal = goals.findFirstByUserIdAndAccountIdAndReserveTrue(owner, accountId);
        if (reserveGoal.isPresent()) {
            var goal = reserveGoal.get();
            LocalDate savingStart = goal.getDtInicio() != null ? goal.getDtInicio()
                    : YearMonth.parse(goal.getPeriodMonth()).atDay(1);
            BigDecimal saved = nz(goal.getInitialBalance())
                    .add(nz(contributions.sumForGoalAndPeriod(goal.getId(), owner, savingStart, today.plusDays(1))));
            BigDecimal reserveMonths = livingCost == null || livingCost.signum() == 0 ? null
                    : saved.divide(livingCost, 1, RoundingMode.HALF_UP);
            reserve = new DashboardSummaryResponse.Reserve(goal.getId().toString(), goal.getTitle(), saved, reserveMonths);
        }

        List<DashboardSummaryResponse.CategoryShare> topCategories = new ArrayList<>();
        for (Object[] row : transactions.topExpenseCategories(owner, accountId, monthStart, monthToDateEnd,
                PageRequest.of(0, TOP_CATEGORIES))) {
            BigDecimal amount = (BigDecimal) row[4];
            BigDecimal share = monthExpenses.signum() == 0 ? ZERO
                    : amount.multiply(BigDecimal.valueOf(100)).divide(monthExpenses, 1, RoundingMode.HALF_UP);
            topCategories.add(new DashboardSummaryResponse.CategoryShare(
                    row[0] == null ? null : row[0].toString(), (String) row[1], (String) row[2], amount, share));
        }

        // Faturas em aberto: compras OK até hoje menos pagamentos, por cartão.
        List<DashboardSummaryResponse.CardInvoiceShare> cardShares = new ArrayList<>();
        BigDecimal openInvoicesTotal = ZERO;
        for (CreditCard card : cards.findAllByAccountIdAndStatus(accountId, CardStatus.ACTIVE)) {
            BigDecimal open = ZERO;
            for (CreditCardInvoiceService.Invoice invoice : invoices.openInvoices(card, owner, today))
                open = open.add(invoice.remaining());
            if (open.signum() <= 0) continue;
            openInvoicesTotal = openInvoicesTotal.add(open);
            cardShares.add(new DashboardSummaryResponse.CardInvoiceShare(card.getId(), card.getName(), open));
        }
        cardShares.sort(Comparator.comparing(DashboardSummaryResponse.CardInvoiceShare::total).reversed());

        return new DashboardSummaryResponse(accountId, horizonDays, Instant.now(),
                new DashboardSummaryResponse.Cash(projection.currentBalance(), monthIncome, monthExpenses,
                        monthNet, projection.closingBalance()),
                new DashboardSummaryResponse.Investments(investmentTotal, monthContributions, monthWithdrawals,
                        monthContributions.subtract(monthWithdrawals), investmentProjection),
                new DashboardSummaryResponse.NetWorth(
                        // A fatura é dívida: entra na foto de hoje. O projetado já inclui os
                        // pagamentos previstos no saldo, então não subtrai de novo.
                        projection.currentBalance().add(investmentTotal).subtract(openInvoicesTotal),
                        projection.closingBalance().add(investmentProjection)),
                new DashboardSummaryResponse.LivingCost(livingCost, livingCostMonths, essentialExpenses, reserve),
                topCategories,
                new DashboardSummaryResponse.Cards(openInvoicesTotal, cardShares));
    }

    @Override
    @Transactional(readOnly = true)
    public DashboardReportResponse reports(String accountId, int months) {
        accounts.requireAccess(accountId);
        UUID owner = accounts.ownerOf(accountId);
        int window = Math.max(REPORT_MIN_MONTHS, Math.min(months, REPORT_MAX_MONTHS));
        LocalDate today = LocalDate.now(UTC);
        YearMonth current = YearMonth.from(today);
        YearMonth firstMonth = current.minusMonths(window - 1L);
        Date start = atStartOfDay(firstMonth.atDay(1));
        Date end = atStartOfDay(today.plusDays(1));

        Map<YearMonth, MonthTotals> flows = new LinkedHashMap<>();
        for (int offset = 0; offset < window; offset++) flows.put(firstMonth.plusMonths(offset), new MonthTotals());
        for (Object[] row : transactions.sumByMonthAndClassificationBetween(owner, accountId, start, end)) {
            YearMonth month = YearMonth.of(((Number) row[0]).intValue(), ((Number) row[1]).intValue());
            MonthTotals totals = flows.get(month);
            if (totals == null) continue; // fora da janela (fuso/data limítrofe)
            totals.add(Boolean.TRUE.equals(row[2]), (CategoryClassification) row[3], (BigDecimal) row[4]);
        }

        List<DashboardReportResponse.MonthFlow> monthly = new ArrayList<>();
        BigDecimal income = ZERO;
        BigDecimal expenses = ZERO;
        BigDecimal essential = ZERO;
        BigDecimal recreation = ZERO;
        BigDecimal investments = ZERO;
        for (Map.Entry<YearMonth, MonthTotals> entry : flows.entrySet()) {
            MonthTotals totals = entry.getValue();
            BigDecimal net = totals.income.subtract(totals.expenses);
            monthly.add(new DashboardReportResponse.MonthFlow(entry.getKey().toString(), totals.income,
                    totals.expenses, net, totals.essential, totals.recreation, totals.investments));
            income = income.add(totals.income);
            expenses = expenses.add(totals.expenses);
            essential = essential.add(totals.essential);
            recreation = recreation.add(totals.recreation);
            investments = investments.add(totals.investments);
        }
        BigDecimal net = income.subtract(expenses);

        List<DashboardReportResponse.CategoryAmount> categories = new ArrayList<>();
        for (Object[] row : transactions.topExpenseCategories(owner, accountId, start, end,
                PageRequest.of(0, REPORT_CATEGORIES))) {
            BigDecimal amount = (BigDecimal) row[4];
            BigDecimal share = expenses.signum() == 0 ? ZERO
                    : amount.multiply(BigDecimal.valueOf(100)).divide(expenses, 1, RoundingMode.HALF_UP);
            CategoryClassification classification = (CategoryClassification) row[3];
            categories.add(new DashboardReportResponse.CategoryAmount(
                    row[0] == null ? null : row[0].toString(), (String) row[1], (String) row[2],
                    classification == null ? null : classification.name(), amount, share));
        }

        return new DashboardReportResponse(accountId, window, Instant.now(),
                firstMonth.toString(), current.toString(),
                new DashboardReportResponse.Totals(income, expenses, net, savingsRate(net, income),
                        essential, recreation, investments),
                monthly, categories);
    }

    private static Date atStartOfDay(LocalDate date) {
        return Date.from(date.atStartOfDay(UTC).toInstant());
    }

    // Percentual do resultado sobre a receita do período; sem receita não há base.
    static BigDecimal savingsRate(BigDecimal net, BigDecimal income) {
        if (income == null || income.signum() <= 0) return ZERO.setScale(1, RoundingMode.HALF_UP);
        return net.multiply(BigDecimal.valueOf(100)).divide(income, 1, RoundingMode.HALF_UP);
    }

    /** Acumulador de um mês: investimento fica separado do consumo. */
    private static final class MonthTotals {
        private BigDecimal income = ZERO;
        private BigDecimal expenses = ZERO;
        private BigDecimal essential = ZERO;
        private BigDecimal recreation = ZERO;
        private BigDecimal investments = ZERO;

        private void add(boolean income, CategoryClassification classification, BigDecimal value) {
            if (classification == CategoryClassification.INVESTMENT) {
                investments = investments.add(income ? value.negate() : value);
                return;
            }
            if (income) {
                this.income = this.income.add(value);
                return;
            }
            expenses = expenses.add(value);
            if (classification == CategoryClassification.ESSENTIAL) essential = essential.add(value);
            else if (classification == CategoryClassification.RECREATION) recreation = recreation.add(value);
        }
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? ZERO : value;
    }

    // Divisor = meses com dados na janela; sem dados a média é zero.
    static BigDecimal perMonthAverage(BigDecimal total, int monthsWithData, int scale) {
        if (monthsWithData == 0) return ZERO;
        return total.divide(BigDecimal.valueOf(monthsWithData), scale, RoundingMode.HALF_UP);
    }

    // Com menos de 3 meses completos de despesas essenciais a média seria distorcida;
    // nesse caso fica nula para a UI orientar o usuário a continuar usando o sistema.
    static BigDecimal livingCostAverage(BigDecimal essentialTotal, int monthsWithData) {
        if (monthsWithData < LIVING_COST_MIN_MONTHS) return null;
        return perMonthAverage(essentialTotal, monthsWithData, 2);
    }

    private LocalDate nextDate(LocalDate today, int day) {
        YearMonth month = YearMonth.from(today);
        LocalDate candidate = month.atDay(Math.min(day, month.lengthOfMonth()));
        if (candidate.isBefore(today)) {
            YearMonth next = month.plusMonths(1);
            candidate = next.atDay(Math.min(day, next.lengthOfMonth()));
        }
        return candidate;
    }
}
