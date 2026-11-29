package com.rinkosh.lms.auth.exception;

import com.rinkosh.lms.common.exception.DomainException;
import org.springframework.http.HttpStatus;

public class ResourceNotFoundException extends DomainException {

    public ResourceNotFoundException(String message) {
        super(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", message);
    }
}
