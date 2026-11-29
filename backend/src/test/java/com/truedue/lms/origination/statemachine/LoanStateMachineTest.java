package com.truedue.lms.origination.statemachine;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.truedue.lms.auth.entity.RoleName;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class LoanStateMachineTest {

    private LoanStateMachine loanStateMachine;

    @BeforeEach
    void setUp() {
        loanStateMachine = new LoanStateMachine();
    }

    // --- Valid transitions ---

    @Test
    void draftToSubmittedAllowedForCustomer() {
        assertTrue(loanStateMachine.canTransition(LoanStatus.DRAFT, LoanStatus.SUBMITTED, RoleName.CUSTOMER));
        assertDoesNotThrow(() -> loanStateMachine.validateTransition(
                LoanStatus.DRAFT, LoanStatus.SUBMITTED, RoleName.CUSTOMER));
    }

    @Test
    void submittedToUnderReviewAllowedForLoanOfficer() {
        assertTrue(loanStateMachine.canTransition(
                LoanStatus.SUBMITTED, LoanStatus.UNDER_REVIEW, RoleName.LOAN_OFFICER));
        assertDoesNotThrow(() -> loanStateMachine.validateTransition(
                LoanStatus.SUBMITTED, LoanStatus.UNDER_REVIEW, RoleName.LOAN_OFFICER));
    }

    @Test
    void underReviewToApprovedAllowedForApprover() {
        assertTrue(loanStateMachine.canTransition(
                LoanStatus.UNDER_REVIEW, LoanStatus.APPROVED, RoleName.APPROVER));
        assertDoesNotThrow(() -> loanStateMachine.validateTransition(
                LoanStatus.UNDER_REVIEW, LoanStatus.APPROVED, RoleName.APPROVER));
    }

    @Test
    void underReviewToRejectedAllowedForApprover() {
        assertTrue(loanStateMachine.canTransition(
                LoanStatus.UNDER_REVIEW, LoanStatus.REJECTED, RoleName.APPROVER));
        assertDoesNotThrow(() -> loanStateMachine.validateTransition(
                LoanStatus.UNDER_REVIEW, LoanStatus.REJECTED, RoleName.APPROVER));
    }

    @Test
    void approvedToDisbursedAllowedForApprover() {
        assertTrue(loanStateMachine.canTransition(
                LoanStatus.APPROVED, LoanStatus.DISBURSED, RoleName.APPROVER));
        assertDoesNotThrow(() -> loanStateMachine.validateTransition(
                LoanStatus.APPROVED, LoanStatus.DISBURSED, RoleName.APPROVER));
    }

    // --- Invalid state transitions ---

    @Test
    void draftToUnderReviewIsInvalid() {
        assertInvalidTransition(LoanStatus.DRAFT, LoanStatus.UNDER_REVIEW, RoleName.LOAN_OFFICER);
    }

    @Test
    void draftToApprovedIsInvalid() {
        assertInvalidTransition(LoanStatus.DRAFT, LoanStatus.APPROVED, RoleName.ADMIN);
    }

    @Test
    void draftToRejectedIsInvalid() {
        assertInvalidTransition(LoanStatus.DRAFT, LoanStatus.REJECTED, RoleName.ADMIN);
    }

    @Test
    void submittedToApprovedIsInvalid() {
        assertInvalidTransition(LoanStatus.SUBMITTED, LoanStatus.APPROVED, RoleName.APPROVER);
    }

    @Test
    void submittedToRejectedIsInvalid() {
        assertInvalidTransition(LoanStatus.SUBMITTED, LoanStatus.REJECTED, RoleName.APPROVER);
    }

    @Test
    void submittedToDraftIsInvalid() {
        assertInvalidTransition(LoanStatus.SUBMITTED, LoanStatus.DRAFT, RoleName.CUSTOMER);
    }

    @Test
    void underReviewToDraftIsInvalid() {
        assertInvalidTransition(LoanStatus.UNDER_REVIEW, LoanStatus.DRAFT, RoleName.ADMIN);
    }

    @Test
    void underReviewToSubmittedIsInvalid() {
        assertInvalidTransition(LoanStatus.UNDER_REVIEW, LoanStatus.SUBMITTED, RoleName.LOAN_OFFICER);
    }

    @Test
    void approvedToRejectedIsInvalid() {
        assertInvalidTransition(LoanStatus.APPROVED, LoanStatus.REJECTED, RoleName.ADMIN);
    }

    @Test
    void rejectedToApprovedIsInvalid() {
        assertInvalidTransition(LoanStatus.REJECTED, LoanStatus.APPROVED, RoleName.ADMIN);
    }

    @Test
    void selfTransitionIsInvalid() {
        assertInvalidTransition(LoanStatus.DRAFT, LoanStatus.DRAFT, RoleName.CUSTOMER);
    }

    // --- Invalid role for valid path ---

    @Test
    void draftToSubmittedDisallowedForLoanOfficer() {
        assertInvalidTransition(LoanStatus.DRAFT, LoanStatus.SUBMITTED, RoleName.LOAN_OFFICER);
    }

    @Test
    void submittedToUnderReviewDisallowedForCustomer() {
        assertInvalidTransition(LoanStatus.SUBMITTED, LoanStatus.UNDER_REVIEW, RoleName.CUSTOMER);
    }

    @Test
    void underReviewToApprovedDisallowedForLoanOfficer() {
        assertInvalidTransition(LoanStatus.UNDER_REVIEW, LoanStatus.APPROVED, RoleName.LOAN_OFFICER);
    }

    @Test
    void underReviewToRejectedDisallowedForCustomer() {
        assertInvalidTransition(LoanStatus.UNDER_REVIEW, LoanStatus.REJECTED, RoleName.CUSTOMER);
    }

    @Test
    void approvedToDisbursedDisallowedForLoanOfficer() {
        assertInvalidTransition(LoanStatus.APPROVED, LoanStatus.DISBURSED, RoleName.LOAN_OFFICER);
    }

    private void assertInvalidTransition(LoanStatus from, LoanStatus to, RoleName role) {
        assertFalse(loanStateMachine.canTransition(from, to, role));
        InvalidTransitionException ex = assertThrows(
                InvalidTransitionException.class,
                () -> loanStateMachine.validateTransition(from, to, role)
        );
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
    }
}
