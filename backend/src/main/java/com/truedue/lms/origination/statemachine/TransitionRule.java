package com.truedue.lms.origination.statemachine;

import com.truedue.lms.auth.entity.RoleName;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Defines a permitted origination transition and the roles authorized to execute it.
 */
public record TransitionRule(
        LoanStatus from,
        LoanStatus to,
        Set<RoleName> allowedRoles
) {

    // Single source of truth for allowed origination transitions and permitted roles.
    public static final List<TransitionRule> RULES = List.of(
            new TransitionRule(LoanStatus.DRAFT, LoanStatus.SUBMITTED, Set.of(RoleName.CUSTOMER)),
            new TransitionRule(LoanStatus.DRAFT, LoanStatus.CANCELLED, Set.of(RoleName.CUSTOMER, RoleName.ADMIN)),
            new TransitionRule(LoanStatus.SUBMITTED, LoanStatus.CANCELLED, Set.of(RoleName.CUSTOMER, RoleName.ADMIN)),
            new TransitionRule(LoanStatus.SUBMITTED, LoanStatus.UNDER_REVIEW, Set.of(RoleName.LOAN_OFFICER, RoleName.ADMIN)),
            new TransitionRule(LoanStatus.UNDER_REVIEW, LoanStatus.APPROVED, Set.of(RoleName.APPROVER, RoleName.ADMIN)),
            new TransitionRule(LoanStatus.UNDER_REVIEW, LoanStatus.REJECTED, Set.of(RoleName.APPROVER, RoleName.ADMIN)),
            new TransitionRule(LoanStatus.APPROVED, LoanStatus.DISBURSED, Set.of(RoleName.APPROVER, RoleName.ADMIN))
    );

    public boolean allows(RoleName role) {
        return role != null && allowedRoles.contains(role);
    }

    public static Optional<TransitionRule> find(LoanStatus from, LoanStatus to) {
        return RULES.stream()
                .filter(rule -> rule.from() == from && rule.to() == to)
                .findFirst();
    }
}
