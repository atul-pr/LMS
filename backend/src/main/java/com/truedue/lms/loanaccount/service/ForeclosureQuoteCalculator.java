package com.truedue.lms.loanaccount.service;

import com.truedue.lms.common.exception.ConflictException;
import com.truedue.lms.loanaccount.dto.ForeclosureQuoteResponse;
import com.truedue.lms.loanaccount.entity.EmiInstallment;
import com.truedue.lms.loanaccount.entity.EmiInstallmentStatus;
import com.truedue.lms.loanaccount.entity.LoanAccount;
import com.truedue.lms.loanaccount.entity.LoanAccountStatus;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Shared foreclosure payoff calculator guaranteeing identical math for quotes and foreclosure settlement.
 */
final class ForeclosureQuoteCalculator {

    private static final BigDecimal ZERO_MONEY = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    private ForeclosureQuoteCalculator() {
    }

    static ForeclosureQuoteResponse calculate(
            LoanAccount account,
            List<EmiInstallment> installments,
            Instant now
    ) {
        if (account.getStatus() == LoanAccountStatus.CLOSED
                || account.getStatus() == LoanAccountStatus.WRITTEN_OFF) {
            throw new ConflictException(
                    "LOAN_ACCOUNT_NOT_ACTIVE",
                    "Foreclosure quote is unavailable for a " + account.getStatus().name() + " loan account"
            );
        }

        LocalDate quoteDate = LocalDate.ofInstant(now, ZoneOffset.UTC);
        LocalDate disbursedDate = LocalDate.ofInstant(account.getDisbursedAt(), ZoneOffset.UTC);

        BigDecimal interestDue = ZERO_MONEY;
        boolean countedCurrentPeriod = false;
        LocalDate previousDueDate = disbursedDate;

        for (EmiInstallment installment : installments) {
            if (installment.getStatus() == EmiInstallmentStatus.PAID) {
                previousDueDate = installment.getDueDate();
                continue;
            }

            BigDecimal remainingInterest = installment.remainingInterest().max(BigDecimal.ZERO);
            if (!installment.getDueDate().isAfter(quoteDate)) {
                interestDue = interestDue.add(remainingInterest);
            } else if (!countedCurrentPeriod) {
                countedCurrentPeriod = true;
                if (quoteDate.isAfter(previousDueDate)) {
                    long totalPeriodDays = Math.max(1L, ChronoUnit.DAYS.between(previousDueDate, installment.getDueDate()));
                    long elapsedDays = Math.min(totalPeriodDays, ChronoUnit.DAYS.between(previousDueDate, quoteDate));
                    BigDecimal prorated = remainingInterest
                            .multiply(BigDecimal.valueOf(elapsedDays), MathContext.DECIMAL128)
                            .divide(BigDecimal.valueOf(totalPeriodDays), 2, RoundingMode.HALF_UP);
                    interestDue = interestDue.add(prorated.min(remainingInterest));
                }
            }
            previousDueDate = installment.getDueDate();
        }

        BigDecimal cappedInterest = interestDue.min(account.getOutstandingInterest())
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal principal = account.getOutstandingPrincipal().setScale(2, RoundingMode.HALF_UP);
        BigDecimal penalty = account.getAccruedPenalty().setScale(2, RoundingMode.HALF_UP);
        BigDecimal totalPayoff = principal.add(cappedInterest).add(penalty).setScale(2, RoundingMode.HALF_UP);

        return new ForeclosureQuoteResponse(
                account.getId(),
                account.getAccountNumber(),
                quoteDate,
                principal,
                cappedInterest,
                penalty,
                totalPayoff
        );
    }
}
