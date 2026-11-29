package com.truedue.lms.origination.statemachine;

import com.truedue.lms.auth.entity.RoleName;
import org.springframework.stereotype.Component;

/**
 * Enforces allowed TrueDue loan origination state transitions and actor roles.
 */
@Component
public class LoanStateMachine {

    public boolean canTransition(LoanStatus from, LoanStatus to, RoleName role) {
        // TODO: look up matching TransitionRule for (from, to) and return true only if role is allowed
        throw new UnsupportedOperationException("TODO: implement canTransition");
    }

    public void validateTransition(LoanStatus from, LoanStatus to, RoleName role) {
        // TODO: check canTransition(from, to, role) and throw InvalidTransitionException when disallowed
        throw new UnsupportedOperationException("TODO: implement validateTransition");
    }
}
