package com.truedue.lms.origination.dto;

import java.math.BigDecimal;

public record LoanProductResponse(
        Long id,
        String code,
        String name,
        BigDecimal minAmount,
        BigDecimal maxAmount,
        BigDecimal interestRate,
        BigDecimal processingFeeRate,
        Integer minTenureMonths,
        Integer maxTenureMonths,
        String status
) {
}
