package com.truedue.lms.origination.dto;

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
        Long reviewerId,
        Long approverId,
        String kycResult,
        Integer creditScore,
        String rejectionReason,
        Instant submittedAt,
        Instant decidedAt,
        Long version,
        Instant createdAt,
        Instant updatedAt
) {
}
