package com.rinkosh.lms.auth.exception;

import com.rinkosh.lms.common.exception.DomainException;
import org.springframework.http.HttpStatus;

public class InvalidTokenException extends DomainException {

    public InvalidTokenException(String message) {
        super(HttpStatus.UNAUTHORIZED, "INVALID_TOKEN", message);
    }
}
