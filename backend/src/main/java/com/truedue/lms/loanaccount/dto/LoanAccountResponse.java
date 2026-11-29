package com.truedue.lms.loanaccount.dto;

import com.truedue.lms.loanaccount.entity.LoanAccount;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record LoanAccountResponse(
        Long id,
        String accountNumber,
        Long applicationId,
        Long customerId,
        Long productId,
        BigDecimal principalAmount,
        BigDecimal interestRate,
        Integer tenureMonths,
        BigDecimal outstandingPrincipal,
        BigDecimal outstandingInterest,
        Integer dpd,
        String status,
        Instant disbursedAt,
        LocalDate nextDueDate,
        Instant closedAt,
        Long version,
        Instant createdAt,
        Instant updatedAt
) {

    public static LoanAccountResponse from(LoanAccount account) {
        return new LoanAccountResponse(
                account.getId(),
                account.getAccountNumber(),
                account.getApplicationId(),
                account.getCustomerId(),
                account.getProductId(),
                account.getPrincipalAmount(),
                account.getInterestRate(),
                account.getTenureMonths(),
                account.getOutstandingPrincipal(),
                account.getOutstandingInterest(),
                account.getDpd(),
                account.getStatus().name(),
                account.getDisbursedAt(),
                account.getNextDueDate(),
                account.getClosedAt(),
                account.getVersion(),
                account.getCreatedAt(),
                account.getUpdatedAt()
        );
    }
}
