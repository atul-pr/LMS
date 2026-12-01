package com.truedue.lms.auth.service;

/**
 * Cross-module contract to check whether a user currently holds active or delinquent loan obligations
 * without coupling the auth module directly to customer or loanaccount repositories.
 */
public interface ActiveLoanExposureLookup {

    boolean hasActiveLoansForUser(Long userId);
}
