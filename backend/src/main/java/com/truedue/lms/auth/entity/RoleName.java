package com.truedue.lms.auth.entity;

public enum RoleName {
    CUSTOMER,
    LOAN_OFFICER,
    APPROVER,
    ADMIN;

    public String authority() {
        return "ROLE_" + name();
    }
}
