package com.truedue.lms.common.exception;

import org.springframework.http.HttpStatus;

public class UnprocessableEntityException extends DomainException {

    public UnprocessableEntityException(String code, String message) {
        super(HttpStatus.UNPROCESSABLE_ENTITY, code, message);
    }
}
