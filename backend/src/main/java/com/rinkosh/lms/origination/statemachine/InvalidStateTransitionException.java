package com.rinkosh.lms.origination.statemachine;

import com.rinkosh.lms.common.exception.DomainException;
import org.springframework.http.HttpStatus;

public class InvalidStateTransitionException extends DomainException {

    public InvalidStateTransitionException(LoanApplicationStatus from, LoanApplicationStatus to) {
        super(
                HttpStatus.CONFLICT,
                "INVALID_STATE_TRANSITION",
                "Transition from %s to %s is not allowed".formatted(from, to)
        );
    }

    public InvalidStateTransitionException(String message) {
        super(HttpStatus.CONFLICT, "INVALID_STATE_TRANSITION", message);
    }
}
