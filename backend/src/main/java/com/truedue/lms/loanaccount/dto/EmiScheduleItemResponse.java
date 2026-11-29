package com.truedue.lms.loanaccount.dto;

import com.truedue.lms.loanaccount.entity.EmiInstallment;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record EmiScheduleItemResponse(
        Long id,
        Integer installmentNumber,
        LocalDate dueDate,
        BigDecimal principalDue,
        BigDecimal interestDue,
        BigDecimal totalDue,
        BigDecimal principalPaid,
        BigDecimal interestPaid,
        String status,
        Instant paidAt
) {

    public static EmiScheduleItemResponse from(EmiInstallment installment) {
        return new EmiScheduleItemResponse(
                installment.getId(),
                installment.getInstallmentNumber(),
                installment.getDueDate(),
                installment.getPrincipalDue(),
                installment.getInterestDue(),
                installment.getTotalDue(),
                installment.getPrincipalPaid(),
                installment.getInterestPaid(),
                installment.getStatus().name(),
                installment.getPaidAt()
        );
    }
}
