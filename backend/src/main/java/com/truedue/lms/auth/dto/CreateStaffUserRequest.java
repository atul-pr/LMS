package com.truedue.lms.auth.dto;

import com.truedue.lms.auth.entity.RoleName;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.Set;

public record CreateStaffUserRequest(
        @NotBlank(message = "Full name is required")
        @Size(max = 150, message = "Full name must not exceed 150 characters")
        String fullName,

        @NotBlank(message = "Email is required")
        @Email(message = "Email must be valid")
        @Size(max = 255, message = "Email must not exceed 255 characters")
        String email,

        @NotBlank(message = "Temporary password is required")
        @Size(min = 8, max = 128, message = "Temporary password must be between 8 and 128 characters")
        String temporaryPassword,

        @NotEmpty(message = "At least one role must be assigned")
        Set<RoleName> roles
) {
}
