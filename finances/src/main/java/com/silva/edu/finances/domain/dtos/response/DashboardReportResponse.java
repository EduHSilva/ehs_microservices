package com.silva.edu.finances.domain.dtos.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Relatórios do painel: série mensal, composição das despesas e rankings.
 *
 * <p>Competência (`NORMAL` + `CARD`), sem `TRANSFER`/`INVOICE_PAYMENT`. Aportes e
 * resgates de categoria `INVESTMENT` não entram em receitas/despesas: aparecem em
 * {@code investments} como líquido do mês (aportes − resgates).</p>
 */
public record DashboardReportResponse(
        String accountId,
        int months,
        Instant calculatedAt,
        String fromMonth,
        String toMonth,
        Totals totals,
        List<MonthFlow> monthly,
        List<CategoryAmount> categories) {

    /** Totais do período; `savingsRate` = resultado ÷ receitas (%, 1 casa). */
    public record Totals(BigDecimal income, BigDecimal expenses, BigDecimal net, BigDecimal savingsRate,
                         BigDecimal essential, BigDecimal recreation, BigDecimal investments) {}

    /** Um mês da série; `month` no formato AAAA-MM. */
    public record MonthFlow(String month, BigDecimal income, BigDecimal expenses, BigDecimal net,
                            BigDecimal essential, BigDecimal recreation, BigDecimal investments) {}

    public record CategoryAmount(String categoryId, String title, String color, String classification,
                                 BigDecimal amount, BigDecimal share) {}
}