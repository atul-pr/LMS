package com.truedue.lms.origination.statemachine;

/**
 * Lifecycle states for a TrueDue loan origination workflow.
 */
public enum LoanStatus {
    DRAFT,
    SUBMITTED,
    UNDER_REVIEW,
    APPROVED,
    REJECTED,
    DISBURSED,
    CANCELLED
}
