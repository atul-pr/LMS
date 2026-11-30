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
        BigDecimal accruedPenalty,
        Integer dpd,
        String classification,
        String status,
        Instant disbursedAt,
        LocalDate nextDueDate,
        Instant closedAt,
        String writeOffReason,
        Instant writtenOffAt,
        Long version,
        Instant createdAt,
        Instant updatedAt
) {

    public LoanAccountResponse(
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
        this(
                id,
                accountNumber,
                applicationId,
                customerId,
                productId,
                principalAmount,
                interestRate,
                tenureMonths,
                outstandingPrincipal,
                outstandingInterest,
                BigDecimal.ZERO.setScale(2),
                dpd,
                "STANDARD",
                status,
                disbursedAt,
                nextDueDate,
                closedAt,
                null,
                null,
                version,
                createdAt,
                updatedAt
        );
    }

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
                account.getAccruedPenalty(),
                account.getDpd(),
                account.getClassification() != null ? account.getClassification().name() : "STANDARD",
                account.getStatus().name(),
                account.getDisbursedAt(),
                account.getNextDueDate(),
                account.getClosedAt(),
                account.getWriteOffReason(),
                account.getWrittenOffAt(),
                account.getVersion(),
                account.getCreatedAt(),
                account.getUpdatedAt()
        );
    }
}
