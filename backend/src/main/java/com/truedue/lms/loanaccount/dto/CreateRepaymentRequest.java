package com.truedue.lms.loanaccount.dto;

import com.truedue.lms.loanaccount.entity.PaymentMethod;
import com.truedue.lms.loanaccount.entity.RepaymentMode;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record CreateRepaymentRequest(
        @NotNull(message = "Repayment amount is required")
        @DecimalMin(value = "0.01", message = "Repayment amount must be positive")
        @Digits(integer = 17, fraction = 2, message = "Repayment amount must have at most 2 decimal places")
        BigDecimal amount,

        PaymentMethod paymentMethod,

        RepaymentMode mode
) {
    public CreateRepaymentRequest(BigDecimal amount, PaymentMethod paymentMethod) {
        this(amount, paymentMethod, RepaymentMode.REGULAR);
    }
}
