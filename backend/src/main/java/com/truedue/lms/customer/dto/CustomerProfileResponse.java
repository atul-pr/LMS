package com.truedue.lms.customer.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record CustomerProfileResponse(
        Long id,
        Long userId,
        String fullName,
        String email,
        String phone,
        String nationalIdMasked,
        LocalDate dateOfBirth,
        BigDecimal monthlyIncome,
        Integer creditScore,
        String kycStatus,
        Instant createdAt,
        Instant updatedAt
) {
}
