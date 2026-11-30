package com.truedue.lms.loanaccount.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Single scheduled EMI installment belonging to a disbursed LoanAccount.
 */
@Entity
@Table(name = "emi_schedule")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EmiInstallment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "loan_account_id", nullable = false)
    private Long loanAccountId;

    @Column(name = "installment_number", nullable = false)
    private Integer installmentNumber;

    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    @Column(name = "principal_due", nullable = false, precision = 19, scale = 2)
    private BigDecimal principalDue;

    @Column(name = "interest_due", nullable = false, precision = 19, scale = 2)
    private BigDecimal interestDue;

    @Column(name = "total_due", nullable = false, precision = 19, scale = 2)
    private BigDecimal totalDue;

    @Column(name = "principal_paid", nullable = false, precision = 19, scale = 2)
    private BigDecimal principalPaid = BigDecimal.ZERO;

    @Column(name = "interest_paid", nullable = false, precision = 19, scale = 2)
    private BigDecimal interestPaid = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EmiInstallmentStatus status = EmiInstallmentStatus.PENDING;

    @Column(name = "paid_at")
    private Instant paidAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public EmiInstallment(
            Long loanAccountId,
            Integer installmentNumber,
            LocalDate dueDate,
            BigDecimal principalDue,
            BigDecimal interestDue,
            BigDecimal totalDue,
            Instant now
    ) {
        this.loanAccountId = loanAccountId;
        this.installmentNumber = installmentNumber;
        this.dueDate = dueDate;
        this.principalDue = principalDue;
        this.interestDue = interestDue;
        this.totalDue = totalDue;
        this.principalPaid = BigDecimal.ZERO.setScale(2);
        this.interestPaid = BigDecimal.ZERO.setScale(2);
        this.status = EmiInstallmentStatus.PENDING;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public BigDecimal remainingInterest() {
        return interestDue.subtract(interestPaid);
    }

    public BigDecimal remainingPrincipal() {
        return principalDue.subtract(principalPaid);
    }

    public BigDecimal remainingTotal() {
        return remainingInterest().add(remainingPrincipal());
    }

    public Allocation applyPayment(BigDecimal availableAmount, Instant now) {
        BigDecimal interestApplied = availableAmount.min(remainingInterest());
        BigDecimal afterInterest = availableAmount.subtract(interestApplied);
        BigDecimal principalApplied = afterInterest.min(remainingPrincipal());

        this.interestPaid = this.interestPaid.add(interestApplied);
        this.principalPaid = this.principalPaid.add(principalApplied);
        this.updatedAt = now;

        if (remainingTotal().compareTo(BigDecimal.ZERO) == 0) {
            this.status = EmiInstallmentStatus.PAID;
            this.paidAt = now;
        } else if (interestApplied.add(principalApplied).compareTo(BigDecimal.ZERO) > 0) {
            this.status = EmiInstallmentStatus.PARTIAL;
        }
        return new Allocation(interestApplied, principalApplied);
    }

    public void settleByForeclosure(BigDecimal allocatedInterest, Instant now) {
        this.principalPaid = this.principalDue;
        this.interestPaid = allocatedInterest.max(this.interestPaid);
        this.interestDue = this.interestPaid;
        this.totalDue = this.principalDue.add(this.interestDue);
        this.status = EmiInstallmentStatus.PAID;
        this.paidAt = now;
        this.updatedAt = now;
    }

    public record Allocation(BigDecimal interestApplied, BigDecimal principalApplied) {
    }
}
