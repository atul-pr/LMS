package com.truedue.lms.loanaccount.dto;

import com.truedue.lms.loanaccount.entity.LoanAccountStatus;
import com.truedue.lms.loanaccount.entity.PaymentMethod;
import com.truedue.lms.loanaccount.entity.Repayment;
import com.truedue.lms.loanaccount.entity.RepaymentStatus;
import java.math.BigDecimal;
import java.time.Instant;

public record RepaymentResponse(
        Long id,
        Long loanAccountId,
        BigDecimal amount,
        BigDecimal principalComponent,
        BigDecimal interestComponent,
        String paymentReference,
        PaymentMethod paymentMethod,
        RepaymentStatus status,
        BigDecimal outstandingPrincipal,
        BigDecimal outstandingInterest,
        LoanAccountStatus accountStatus,
        Instant paidAt
) {

    public static RepaymentResponse from(
            Repayment repayment,
            BigDecimal outstandingPrincipal,
            BigDecimal outstandingInterest,
            LoanAccountStatus accountStatus
    ) {
        return new RepaymentResponse(
                repayment.getId(),
                repayment.getLoanAccountId(),
                repayment.getAmount(),
                repayment.getPrincipalComponent(),
                repayment.getInterestComponent(),
                repayment.getPaymentReference(),
                repayment.getPaymentMethod(),
                repayment.getStatus(),
                outstandingPrincipal,
                outstandingInterest,
                accountStatus,
                repayment.getPaidAt()
        );
    }
}
