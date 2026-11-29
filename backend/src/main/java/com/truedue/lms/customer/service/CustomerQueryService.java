package com.truedue.lms.customer.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

/**
 * Cross-module read contract for customer lookups; other modules must never access CustomerRepository directly.
 */
public interface CustomerQueryService {

    Optional<CustomerSummary> findByUserId(Long userId);

    Optional<CustomerSummary> findById(Long customerId);

    record CustomerSummary(
            Long id,
            Long userId,
            String fullName,
            String email,
            String nationalIdMasked,
            LocalDate dateOfBirth,
            String kycStatus,
            BigDecimal monthlyIncome
    ) {
    }
}
