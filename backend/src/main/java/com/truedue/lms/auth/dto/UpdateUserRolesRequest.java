package com.truedue.lms.auth.dto;

import com.truedue.lms.auth.entity.RoleName;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.Set;

public record UpdateUserRolesRequest(
        @NotEmpty(message = "At least one role is required")
        Set<@NotNull(message = "Role must not be null") RoleName> roles
) {
}
