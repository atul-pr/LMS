package com.truedue.lms.origination.dto;

import com.truedue.lms.origination.entity.LoanProductStatus;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record UpdateProductRateRequest(
        @NotNull(message = "Interest rate is required")
        @DecimalMin(value = "0.0000", message = "Interest rate must not be negative")
        @Digits(integer = 3, fraction = 4, message = "Interest rate format invalid")
        BigDecimal interestRate,

        @NotNull(message = "Processing fee rate is required")
        @DecimalMin(value = "0.0000", message = "Processing fee rate must not be negative")
        @Digits(integer = 3, fraction = 4, message = "Processing fee rate format invalid")
        BigDecimal processingFeeRate,

        LoanProductStatus status
) {
}
