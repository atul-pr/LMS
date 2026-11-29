package com.truedue.lms.customer.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

public record CreateCustomerProfileRequest(
        @NotBlank(message = "Full name is required")
        @Size(max = 150, message = "Full name must not exceed 150 characters")
        String fullName,

        @NotBlank(message = "Email is required")
        @Email(message = "Email must be valid")
        @Size(max = 255, message = "Email must not exceed 255 characters")
        String email,

        @NotBlank(message = "Phone is required")
        @Size(min = 7, max = 20, message = "Phone must be between 7 and 20 characters")
        @Pattern(regexp = "^[+0-9()\\-\\s]{7,20}$", message = "Phone must contain only digits and standard separators")
        String phone,

        @NotBlank(message = "Masked national ID is required")
        @Size(min = 4, max = 32, message = "Masked national ID must be between 4 and 32 characters")
        String nationalIdMasked,

        @NotNull(message = "Date of birth is required")
        @Past(message = "Date of birth must be in the past")
        LocalDate dateOfBirth,

        @NotNull(message = "Monthly income is required")
        @DecimalMin(value = "0.00", message = "Monthly income cannot be negative")
        @Digits(integer = 17, fraction = 2, message = "Monthly income must have at most 2 decimal places")
        BigDecimal monthlyIncome
) {
}
