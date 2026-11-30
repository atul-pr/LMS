package com.truedue.lms.origination.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record CreateLoanProductRequest(
        @NotBlank(message = "Product code is required")
        @Size(max = 50, message = "Product code must not exceed 50 characters")
        @Pattern(regexp = "^[A-Za-z0-9_-]{2,50}$", message = "Product code may contain letters, digits, '-' or '_'")
        String code,

        @NotBlank(message = "Product name is required")
        @Size(max = 150, message = "Product name must not exceed 150 characters")
        String name,

        @NotNull(message = "Minimum amount is required")
        @DecimalMin(value = "1.00", message = "Minimum amount must be at least 1.00")
        @Digits(integer = 17, fraction = 2, message = "Minimum amount format invalid")
        BigDecimal minAmount,

        @NotNull(message = "Maximum amount is required")
        @DecimalMin(value = "1.00", message = "Maximum amount must be at least 1.00")
        @Digits(integer = 17, fraction = 2, message = "Maximum amount format invalid")
        BigDecimal maxAmount,

        @NotNull(message = "Interest rate is required")
        @DecimalMin(value = "0.0000", message = "Interest rate must not be negative")
        @Digits(integer = 3, fraction = 4, message = "Interest rate format invalid")
        BigDecimal interestRate,

        @NotNull(message = "Processing fee rate is required")
        @DecimalMin(value = "0.0000", message = "Processing fee rate must not be negative")
        @Digits(integer = 3, fraction = 4, message = "Processing fee rate format invalid")
        BigDecimal processingFeeRate,

        @NotNull(message = "Minimum tenure is required")
        @Min(value = 1, message = "Minimum tenure must be at least 1 month")
        Integer minTenureMonths,

        @NotNull(message = "Maximum tenure is required")
        @Min(value = 1, message = "Maximum tenure must be at least 1 month")
        Integer maxTenureMonths
) {
}
