package com.truedue.lms.origination.entity;

import com.truedue.lms.origination.statemachine.LoanStatus;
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

    @Column(name = "reviewer_id")
    private Long reviewerId;

    @Column(name = "approver_id")
    private Long approverId;

    @Column(name = "kyc_result", length = 20)
    private String kycResult;

    @Column(name = "credit_score")
    private Integer creditScore;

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
    private LoanStatus status = LoanStatus.DRAFT;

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
        this.status = LoanStatus.DRAFT;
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
        this.status = LoanStatus.SUBMITTED;
        this.submittedAt = now;
        this.updatedAt = now;
    }

    public void markUnderReview(Long reviewerUserId, String kycResult, Integer creditScore, Instant now) {
        this.status = LoanStatus.UNDER_REVIEW;
        this.reviewedBy = reviewerUserId;
        this.reviewerId = reviewerUserId;
        this.kycResult = kycResult;
        this.creditScore = creditScore;
        this.updatedAt = now;
    }

    public void markApproved(Long approverUserId, Instant now) {
        this.status = LoanStatus.APPROVED;
        this.reviewedBy = approverUserId;
        this.approverId = approverUserId;
        this.decidedAt = now;
        this.updatedAt = now;
    }

    public void markRejected(Long approverUserId, String reason, Instant now) {
        this.status = LoanStatus.REJECTED;
        this.reviewedBy = approverUserId;
        this.approverId = approverUserId;
        this.rejectionReason = reason;
        this.decidedAt = now;
        this.updatedAt = now;
    }

    public void markDisbursed(Instant now) {
        this.status = LoanStatus.DISBURSED;
        this.updatedAt = now;
    }

    public void markCancelled(Instant now) {
        this.status = LoanStatus.CANCELLED;
        this.updatedAt = now;
    }
}
