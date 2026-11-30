package com.truedue.lms.loanaccount.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record WriteOffLoanAccountRequest(
        @NotBlank(message = "Write-off reason is required")
        @Size(max = 500, message = "Write-off reason must not exceed 500 characters")
        String reason
) {
}
