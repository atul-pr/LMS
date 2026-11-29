package com.rinkosh.lms.origination.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record LoanApplicationResponse(
        Long id,
        String applicationNumber,
        Long customerId,
        Long productId,
        String productCode,
        String productName,
        BigDecimal requestedAmount,
        Integer tenureMonths,
        BigDecimal proposedInterestRate,
        String purpose,
        String status,
        Long reviewedBy,
        String rejectionReason,
        Instant submittedAt,
        Instant decidedAt,
        Long version,
        Instant createdAt,
        Instant updatedAt
) {
}
