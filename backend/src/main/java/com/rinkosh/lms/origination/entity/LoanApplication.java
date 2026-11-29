package com.rinkosh.lms.origination.entity;

import com.rinkosh.lms.origination.statemachine.LoanApplicationStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "loan_applications")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LoanApplication {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "application_number", nullable = false, unique = true, length = 40)
    private String applicationNumber;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private LoanProduct product;

    @Column(name = "reviewed_by")
    private Long reviewedBy;

    @Column(name = "requested_amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal requestedAmount;

    @Column(name = "tenure_months", nullable = false)
    private Integer tenureMonths;

    @Column(name = "proposed_interest_rate", nullable = false, precision = 7, scale = 4)
    private BigDecimal proposedInterestRate;

    @Column(nullable = false, length = 255)
    private String purpose;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private LoanApplicationStatus status = LoanApplicationStatus.DRAFT;

    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    @Column(name = "submitted_at")
    private Instant submittedAt;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Version
    @Column(nullable = false)
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public LoanApplication(
            String applicationNumber,
            Long customerId,
            LoanProduct product,
            BigDecimal requestedAmount,
            Integer tenureMonths,
            String purpose,
            Instant now
    ) {
        this.applicationNumber = applicationNumber;
        this.customerId = customerId;
        this.product = product;
        this.requestedAmount = requestedAmount;
        this.tenureMonths = tenureMonths;
        this.proposedInterestRate = product.getInterestRate();
        this.purpose = purpose;
        this.status = LoanApplicationStatus.DRAFT;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void updateDraft(
            LoanProduct product,
            BigDecimal requestedAmount,
            Integer tenureMonths,
            String purpose,
            Instant now
    ) {
        this.product = product;
        this.requestedAmount = requestedAmount;
        this.tenureMonths = tenureMonths;
        this.proposedInterestRate = product.getInterestRate();
        this.purpose = purpose;
        this.updatedAt = now;
    }

    public void markSubmitted(Instant now) {
        this.status = LoanApplicationStatus.SUBMITTED;
        this.submittedAt = now;
        this.updatedAt = now;
    }

    public void markUnderReview(Long reviewerUserId, Instant now) {
        this.status = LoanApplicationStatus.UNDER_REVIEW;
        this.reviewedBy = reviewerUserId;
        this.updatedAt = now;
    }

    public void markApproved(Long approverUserId, Instant now) {
        this.status = LoanApplicationStatus.APPROVED;
        this.reviewedBy = approverUserId;
        this.decidedAt = now;
        this.updatedAt = now;
    }

    public void markRejected(Long approverUserId, String reason, Instant now) {
        this.status = LoanApplicationStatus.REJECTED;
        this.reviewedBy = approverUserId;
        this.rejectionReason = reason;
        this.decidedAt = now;
        this.updatedAt = now;
    }
}
