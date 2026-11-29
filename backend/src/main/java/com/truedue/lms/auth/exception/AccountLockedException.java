package com.truedue.lms.auth.exception;

import com.truedue.lms.common.exception.DomainException;
import org.springframework.http.HttpStatus;

public class AccountLockedException extends DomainException {

    public AccountLockedException(String message) {
        super(HttpStatus.LOCKED, "ACCOUNT_LOCKED", message);
    }
}
