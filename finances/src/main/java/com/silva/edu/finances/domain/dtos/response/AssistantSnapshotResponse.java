package com.silva.edu.finances.domain.dtos.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Snapshot compacto e somente leitura dos dados de uma conta, montado para o
 * assistente de IA. Dinheiro em {@link BigDecimal}; {@code amount} é sempre
 * positivo e {@code income} indica a direção do lançamento.
 */
public record AssistantSnapshotResponse(
        Instant generatedAt,
        String month,
        Account account,
        Cash cash,
        Investments investments,
        NetWorth netWorth,
        LivingCost livingCost,
        List<CategoryShare> topCategories,
        List<PendingItem> pending,
        List<MonthFlow> monthly,
        Totals totals,
        List<GoalSummary> goals,
        List<Card> cards,
        List<TransactionLine> transactions) {

    public record Account(String id, String name, String type, String currency, String role, BigDecimal balance) {}

    /** Posição de caixa atual e do mês corrente (não do mês consultado). */
    public record Cash(BigDecimal currentBalance, BigDecimal monthIncome, BigDecimal monthExpenses,
                       BigDecimal monthNet, BigDecimal projectedClosingBalance) {}

    public record Investments(BigDecimal total, BigDecimal monthContributions, BigDecimal monthWithdrawals,
                              BigDecimal monthNet, BigDecimal projectedClosingBalance) {}

    public record NetWorth(BigDecimal current, BigDecimal projected) {}

    public record LivingCost(BigDecimal monthlyAverage, int months, BigDecimal total) {}

    public record CategoryShare(String title, BigDecimal amount, BigDecimal share) {}

    public record PendingItem(String kind, String title, BigDecimal amount, boolean income,
                              LocalDate date, String status) {}

    /** Um mês da série; {@code month} no formato AAAA-MM. */
    public record MonthFlow(String month, BigDecimal income, BigDecimal expenses, BigDecimal net,
                            BigDecimal essential, BigDecimal recreation, BigDecimal investments) {}

    public record Totals(BigDecimal income, BigDecimal expenses, BigDecimal net, BigDecimal savingsRate,
                         BigDecimal investments) {}

    public record GoalSummary(String title, String periodMonth, BigDecimal expected, BigDecimal realized,
                              BigDecimal progress, BigDecimal objective, BigDecimal saved,
                              BigDecimal objectiveProgress) {}

    public record Card(String name, BigDecimal cardLimit, BigDecimal openInvoiceTotal,
                       int closingDay, int dueDay, String status) {}

    public record TransactionLine(LocalDate date, String title, BigDecimal amount, boolean income,
                                  String category, String status, String entryType, String card) {}
}
