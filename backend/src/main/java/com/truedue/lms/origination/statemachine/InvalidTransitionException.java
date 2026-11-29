package com.truedue.lms.origination.statemachine;

import com.truedue.lms.auth.entity.RoleName;
import com.truedue.lms.common.exception.DomainException;
import org.springframework.http.HttpStatus;

/**
 * Thrown when a loan status transition or actor role violates the origination workflow rules.
 */
public class InvalidTransitionException extends DomainException {

    public InvalidTransitionException(LoanStatus from, LoanStatus to, RoleName role) {
        super(
                HttpStatus.CONFLICT,
                "INVALID_LOAN_TRANSITION",
                "Transition from %s to %s is not permitted for role %s".formatted(from, to, role)
        );
    }
}
