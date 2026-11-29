package com.truedue.lms.origination.dto;

import java.math.BigDecimal;

public record ProductRateConfigResponse(
        Long productId,
        String code,
        BigDecimal interestRate,
        BigDecimal processingFeeRate,
        String status
) {
}
