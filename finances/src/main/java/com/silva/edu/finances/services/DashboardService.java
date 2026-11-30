package com.silva.edu.finances.services;

import com.silva.edu.finances.domain.dtos.response.DashboardPendingResponse;
import com.silva.edu.finances.domain.dtos.response.DashboardReportResponse;
import com.silva.edu.finances.domain.dtos.response.DashboardSummaryResponse;
import com.silva.edu.finances.domain.dtos.response.InvestmentSummaryResponse;

public interface DashboardService {
    DashboardPendingResponse pending(String accountId, int horizonDays);

    InvestmentSummaryResponse investments(String accountId);

    DashboardSummaryResponse summary(String accountId, int horizonDays);

    /** Série mensal dos últimos {@code months} meses (mês corrente incluso, até hoje). */
    DashboardReportResponse reports(String accountId, int months);
}
