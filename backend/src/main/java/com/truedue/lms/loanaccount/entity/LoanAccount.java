package com.truedue.lms.loanaccount.entity;

import com.truedue.lms.monitoring.domain.OverdueClassification;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Active serviced loan account created upon disbursement of an approved application.
 */
@Entity
@Table(name = "loan_accounts")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LoanAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "account_number", nullable = false, unique = true, length = 40)
    private String accountNumber;

    @Column(name = "application_id", nullable = false, unique = true)
    private Long applicationId;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "principal_amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal principalAmount;

    @Column(name = "interest_rate", nullable = false, precision = 7, scale = 4)
    private BigDecimal interestRate;

    @Column(name = "tenure_months", nullable = false)
    private Integer tenureMonths;

    @Column(name = "outstanding_principal", nullable = false, precision = 19, scale = 2)
    private BigDecimal outstandingPrincipal;

    @Column(name = "outstanding_interest", nullable = false, precision = 19, scale = 2)
    private BigDecimal outstandingInterest;

    @Column(name = "accrued_penalty", nullable = false, precision = 19, scale = 2)
    private BigDecimal accruedPenalty = BigDecimal.ZERO.setScale(2);

    @Column(name = "last_penalty_accrued_date")
    private LocalDate lastPenaltyAccruedDate;

    @Column(name = "write_off_reason", length = 500)
    private String writeOffReason;

    @Column(name = "written_off_at")
    private Instant writtenOffAt;

    @Column(nullable = false)
    private Integer dpd = 0;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OverdueClassification classification = OverdueClassification.STANDARD;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private LoanAccountStatus status = LoanAccountStatus.ACTIVE;

    @Column(name = "disbursed_at", nullable = false)
    private Instant disbursedAt;

    @Column(name = "next_due_date")
    private LocalDate nextDueDate;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Version
    @Column(nullable = false)
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public LoanAccount(
            String accountNumber,
            Long applicationId,
            Long customerId,
            Long productId,
            BigDecimal principalAmount,
            BigDecimal interestRate,
            Integer tenureMonths,
            BigDecimal outstandingInterest,
            LocalDate nextDueDate,
            Instant disbursedAt
    ) {
        this.accountNumber = accountNumber;
        this.applicationId = applicationId;
        this.customerId = customerId;
        this.productId = productId;
        this.principalAmount = principalAmount;
        this.interestRate = interestRate;
        this.tenureMonths = tenureMonths;
        this.outstandingPrincipal = principalAmount;
        this.outstandingInterest = outstandingInterest;
        this.accruedPenalty = BigDecimal.ZERO.setScale(2);
        this.dpd = 0;
        this.status = LoanAccountStatus.ACTIVE;
        this.disbursedAt = disbursedAt;
        this.nextDueDate = nextDueDate;
        this.createdAt = disbursedAt;
        this.updatedAt = disbursedAt;
    }

    public BigDecimal totalOutstanding() {
        return outstandingPrincipal.add(outstandingInterest).add(accruedPenalty);
    }

    public void applyPayment(
            BigDecimal principalPaid,
            BigDecimal interestPaid,
            LocalDate nextDueDate,
            Instant now
    ) {
        applyPayment(principalPaid, interestPaid, BigDecimal.ZERO, nextDueDate, now);
    }

    public void applyPayment(
            BigDecimal principalPaid,
            BigDecimal interestPaid,
            BigDecimal penaltyPaid,
            LocalDate nextDueDate,
            Instant now
    ) {
        this.outstandingPrincipal = this.outstandingPrincipal.subtract(principalPaid).max(BigDecimal.ZERO);
        this.outstandingInterest = this.outstandingInterest.subtract(interestPaid).max(BigDecimal.ZERO);
        this.accruedPenalty = this.accruedPenalty.subtract(penaltyPaid).max(BigDecimal.ZERO);
        this.nextDueDate = nextDueDate;
        this.updatedAt = now;
        if (this.outstandingPrincipal.compareTo(BigDecimal.ZERO) == 0
                && this.outstandingInterest.compareTo(BigDecimal.ZERO) == 0
                && this.accruedPenalty.compareTo(BigDecimal.ZERO) == 0) {
            this.status = LoanAccountStatus.CLOSED;
            this.closedAt = now;
        }
    }

    public void applyPrepaymentAndReamortize(
            BigDecimal principalPaid,
            BigDecimal interestPaid,
            BigDecimal penaltyPaid,
            BigDecimal newOutstandingInterest,
            int updatedRemainingTenureMonths,
            LocalDate nextDueDate,
            Instant now
    ) {
        this.outstandingPrincipal = this.outstandingPrincipal.subtract(principalPaid).max(BigDecimal.ZERO);
        this.accruedPenalty = this.accruedPenalty.subtract(penaltyPaid).max(BigDecimal.ZERO);
        this.outstandingInterest = newOutstandingInterest.max(BigDecimal.ZERO);
        this.nextDueDate = nextDueDate;
        this.updatedAt = now;
    }

    public void applyForeclosure(
            BigDecimal principalPaid,
            BigDecimal interestPaid,
            BigDecimal penaltyPaid,
            Instant now
    ) {
        this.outstandingPrincipal = BigDecimal.ZERO.setScale(2);
        this.outstandingInterest = BigDecimal.ZERO.setScale(2);
        this.accruedPenalty = BigDecimal.ZERO.setScale(2);
        this.nextDueDate = null;
        this.status = LoanAccountStatus.CLOSED;
        this.closedAt = now;
        this.updatedAt = now;
    }

    public void markWrittenOff(String reason, Instant now) {
        this.status = LoanAccountStatus.WRITTEN_OFF;
        this.writeOffReason = reason;
        this.writtenOffAt = now;
        this.closedAt = now;
        this.nextDueDate = null;
        this.outstandingPrincipal = BigDecimal.ZERO.setScale(2);
        this.outstandingInterest = BigDecimal.ZERO.setScale(2);
        this.accruedPenalty = BigDecimal.ZERO.setScale(2);
        this.updatedAt = now;
    }
}
