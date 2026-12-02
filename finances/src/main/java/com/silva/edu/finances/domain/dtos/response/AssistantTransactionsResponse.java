package com.silva.edu.finances.domain.dtos.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Lançamentos de um período para o assistente de IA. Os totais somam apenas
 * lançamentos confirmados ({@code OK}) de competência ({@code NORMAL} e
 * {@code CARD}); transferências e pagamentos de fatura ficam de fora.
 */
public record AssistantTransactionsResponse(
        String accountId,
        LocalDate from,
        LocalDate to,
        BigDecimal income,
        BigDecimal expenses,
        BigDecimal net,
        int count,
        List<AssistantSnapshotResponse.TransactionLine> items) {
}
