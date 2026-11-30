package com.truedue.lms.loanaccount.dto;

import com.truedue.lms.loanaccount.entity.LoanAccountStatus;
import com.truedue.lms.loanaccount.entity.PaymentMethod;
import com.truedue.lms.loanaccount.entity.Repayment;
import com.truedue.lms.loanaccount.entity.RepaymentMode;
import com.truedue.lms.loanaccount.entity.RepaymentStatus;
import java.math.BigDecimal;
import java.time.Instant;

public record RepaymentResponse(
        Long id,
        Long loanAccountId,
        BigDecimal amount,
        BigDecimal principalComponent,
        BigDecimal interestComponent,
        BigDecimal penaltyComponent,
        RepaymentMode mode,
        String paymentReference,
        PaymentMethod paymentMethod,
        RepaymentStatus status,
        BigDecimal outstandingPrincipal,
        BigDecimal outstandingInterest,
        BigDecimal accruedPenalty,
        LoanAccountStatus accountStatus,
        Instant paidAt
) {

    public RepaymentResponse(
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
        this(
                id,
                loanAccountId,
                amount,
                principalComponent,
                interestComponent,
                BigDecimal.ZERO.setScale(2),
                RepaymentMode.REGULAR,
                paymentReference,
                paymentMethod,
                status,
                outstandingPrincipal,
                outstandingInterest,
                BigDecimal.ZERO.setScale(2),
                accountStatus,
                paidAt
        );
    }

    public static RepaymentResponse from(
            Repayment repayment,
            BigDecimal outstandingPrincipal,
            BigDecimal outstandingInterest,
            BigDecimal accruedPenalty,
            LoanAccountStatus accountStatus
    ) {
        return new RepaymentResponse(
                repayment.getId(),
                repayment.getLoanAccountId(),
                repayment.getAmount(),
                repayment.getPrincipalComponent(),
                repayment.getInterestComponent(),
                repayment.getPenaltyComponent(),
                repayment.getRepaymentMode(),
                repayment.getPaymentReference(),
                repayment.getPaymentMethod(),
                repayment.getStatus(),
                outstandingPrincipal,
                outstandingInterest,
                accruedPenalty,
                accountStatus,
                repayment.getPaidAt()
        );
    }

    public static RepaymentResponse from(
            Repayment repayment,
            BigDecimal outstandingPrincipal,
            BigDecimal outstandingInterest,
            LoanAccountStatus accountStatus
    ) {
        return from(
                repayment,
                outstandingPrincipal,
                outstandingInterest,
                BigDecimal.ZERO.setScale(2),
                accountStatus
        );
    }
}
