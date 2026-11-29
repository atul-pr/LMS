package com.truedue.lms.origination.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record UpdateLoanApplicationDraftRequest(
        @NotNull(message = "Product ID is required")
        Long productId,

        @NotNull(message = "Requested amount is required")
        @DecimalMin(value = "0.01", message = "Requested amount must be greater than zero")
        @Digits(integer = 17, fraction = 2, message = "Requested amount must have at most 2 decimal places")
        BigDecimal requestedAmount,

        @NotNull(message = "Tenure in months is required")
        @Min(value = 1, message = "Tenure must be at least 1 month")
        Integer tenureMonths,

        @NotBlank(message = "Purpose is required")
        @Size(max = 255, message = "Purpose must not exceed 255 characters")
        String purpose,

        Long version
) {
}
