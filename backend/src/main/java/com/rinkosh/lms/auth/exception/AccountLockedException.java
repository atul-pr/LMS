package com.rinkosh.lms.auth.exception;

import com.rinkosh.lms.common.exception.DomainException;
import org.springframework.http.HttpStatus;

public class AccountLockedException extends DomainException {

    public AccountLockedException(String message) {
        super(HttpStatus.LOCKED, "ACCOUNT_LOCKED", message);
    }
}
