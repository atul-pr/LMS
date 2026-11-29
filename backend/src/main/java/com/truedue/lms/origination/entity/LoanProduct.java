package com.truedue.lms.origination.entity;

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
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "loan_products")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LoanProduct {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 50)
    private String code;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(name = "min_amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal minAmount;

    @Column(name = "max_amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal maxAmount;

    @Column(name = "interest_rate", nullable = false, precision = 7, scale = 4)
    private BigDecimal interestRate;

    @Column(name = "processing_fee_rate", nullable = false, precision = 7, scale = 4)
    private BigDecimal processingFeeRate;

    @Column(name = "min_tenure_months", nullable = false)
    private Integer minTenureMonths;

    @Column(name = "max_tenure_months", nullable = false)
    private Integer maxTenureMonths;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private LoanProductStatus status = LoanProductStatus.ACTIVE;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public LoanProduct(
            String code,
            String name,
            BigDecimal minAmount,
            BigDecimal maxAmount,
            BigDecimal interestRate,
            BigDecimal processingFeeRate,
            Integer minTenureMonths,
            Integer maxTenureMonths,
            LoanProductStatus status,
            Instant now
    ) {
        this.code = code;
        this.name = name;
        this.minAmount = minAmount;
        this.maxAmount = maxAmount;
        this.interestRate = interestRate;
        this.processingFeeRate = processingFeeRate;
        this.minTenureMonths = minTenureMonths;
        this.maxTenureMonths = maxTenureMonths;
        this.status = status;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public boolean isActive() {
        return status == LoanProductStatus.ACTIVE;
    }

    public void updateRates(
            BigDecimal interestRate,
            BigDecimal processingFeeRate,
            LoanProductStatus status,
            Instant now
    ) {
        this.interestRate = interestRate;
        this.processingFeeRate = processingFeeRate;
        if (status != null) {
            this.status = status;
        }
        this.updatedAt = now;
    }
}
