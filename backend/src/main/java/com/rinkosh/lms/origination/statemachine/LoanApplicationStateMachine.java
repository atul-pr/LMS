package com.rinkosh.lms.origination.statemachine;

import com.rinkosh.lms.auth.entity.RoleName;
import java.util.Map;
import java.util.Set;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

@Component
public class LoanApplicationStateMachine {

    /**
     * Single source of truth for allowed loan application state transitions and authorized roles.
     */
    private static final Map<Transition, Set<RoleName>> TRANSITION_ROLES = Map.of(
            new Transition(LoanApplicationStatus.DRAFT, LoanApplicationStatus.SUBMITTED),
            Set.of(RoleName.CUSTOMER),

            new Transition(LoanApplicationStatus.SUBMITTED, LoanApplicationStatus.UNDER_REVIEW),
            Set.of(RoleName.LOAN_OFFICER, RoleName.ADMIN),

            new Transition(LoanApplicationStatus.UNDER_REVIEW, LoanApplicationStatus.APPROVED),
            Set.of(RoleName.APPROVER, RoleName.ADMIN),

            new Transition(LoanApplicationStatus.UNDER_REVIEW, LoanApplicationStatus.REJECTED),
            Set.of(RoleName.APPROVER, RoleName.ADMIN)
    );

    public void validateTransition(
            LoanApplicationStatus from,
            LoanApplicationStatus to,
            Set<String> callerRoles
    ) {
        Set<RoleName> allowedRoles = TRANSITION_ROLES.get(new Transition(from, to));
        if (allowedRoles == null) {
            throw new InvalidStateTransitionException(from, to);
        }

        boolean authorized = callerRoles != null && allowedRoles.stream()
                .map(Enum::name)
                .anyMatch(callerRoles::contains);
        if (!authorized) {
            throw new AccessDeniedException(
                    "Role is not permitted to transition loan application from %s to %s".formatted(from, to)
            );
        }
    }

    public Set<RoleName> allowedRolesFor(LoanApplicationStatus from, LoanApplicationStatus to) {
        return TRANSITION_ROLES.getOrDefault(new Transition(from, to), Set.of());
    }

    public boolean isTransitionAllowed(LoanApplicationStatus from, LoanApplicationStatus to) {
        return TRANSITION_ROLES.containsKey(new Transition(from, to));
    }

    private record Transition(LoanApplicationStatus from, LoanApplicationStatus to) {
    }
}
