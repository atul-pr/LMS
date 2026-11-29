package com.truedue.lms.monitoring.dto;

import java.math.BigDecimal;

public record MonitoringSummaryResponse(
        long totalAccounts,
        BigDecimal totalOutstanding,
        BigDecimal overdueAmount,
        long npaCount,
        BigDecimal npaPercentage
) {
}
