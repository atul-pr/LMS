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
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "repayments")
@Getter
@NoArgsConstructor
public class Repayment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "loan_account_id", nullable = false)
    private Long loanAccountId;

    @Column(name = "emi_schedule_id")
    private Long emiScheduleId;

    @Column(name = "amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "principal_component", nullable = false, precision = 19, scale = 2)
    private BigDecimal principalComponent;

    @Column(name = "interest_component", nullable = false, precision = 19, scale = 2)
    private BigDecimal interestComponent;

    @Column(name = "penalty_component", nullable = false, precision = 19, scale = 2)
    private BigDecimal penaltyComponent = BigDecimal.ZERO.setScale(2);

    @Enumerated(EnumType.STRING)
    @Column(name = "repayment_mode", nullable = false, length = 40)
    private RepaymentMode repaymentMode = RepaymentMode.REGULAR;

    @Column(name = "payment_reference", nullable = false, unique = true, length = 100)
    private String paymentReference;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method", nullable = false, length = 30)
    private PaymentMethod paymentMethod;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private RepaymentStatus status;

    @Column(name = "paid_at", nullable = false)
    private Instant paidAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public Repayment(
            Long loanAccountId,
            Long emiScheduleId,
            BigDecimal amount,
            BigDecimal principalComponent,
            BigDecimal interestComponent,
            String paymentReference,
            PaymentMethod paymentMethod,
            RepaymentStatus status,
            Instant paidAt
    ) {
        this(
                loanAccountId,
                emiScheduleId,
                amount,
                principalComponent,
                interestComponent,
                BigDecimal.ZERO.setScale(2),
                RepaymentMode.REGULAR,
                paymentReference,
                paymentMethod,
                status,
                paidAt
        );
    }

    public Repayment(
            Long loanAccountId,
            Long emiScheduleId,
            BigDecimal amount,
            BigDecimal principalComponent,
            BigDecimal interestComponent,
            BigDecimal penaltyComponent,
            RepaymentMode repaymentMode,
            String paymentReference,
            PaymentMethod paymentMethod,
            RepaymentStatus status,
            Instant paidAt
    ) {
        this.loanAccountId = loanAccountId;
        this.emiScheduleId = emiScheduleId;
        this.amount = amount;
        this.principalComponent = principalComponent;
        this.interestComponent = interestComponent;
        this.penaltyComponent = penaltyComponent != null ? penaltyComponent : BigDecimal.ZERO.setScale(2);
        this.repaymentMode = repaymentMode != null ? repaymentMode : RepaymentMode.REGULAR;
        this.paymentReference = paymentReference;
        this.paymentMethod = paymentMethod;
        this.status = status;
        this.paidAt = paidAt;
        this.createdAt = paidAt;
    }
}
