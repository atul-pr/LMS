package com.truedue.lms.origination.statemachine;

import com.truedue.lms.auth.entity.RoleName;
import org.springframework.stereotype.Component;

/**
 * Enforces allowed TrueDue loan origination state transitions and actor roles.
 */
@Component
public class LoanStateMachine {

    public boolean canTransition(LoanStatus from, LoanStatus to, RoleName role) {
        if (from == null || to == null || role == null) {
            return false;
        }
        return TransitionRule.find(from, to)
                .map(rule -> rule.allows(role))
                .orElse(false);
    }

    public void validateTransition(LoanStatus from, LoanStatus to, RoleName role) {
        if (!canTransition(from, to, role)) {
            throw new InvalidTransitionException(from, to, role);
        }
    }
}
