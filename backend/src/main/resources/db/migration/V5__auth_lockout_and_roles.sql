ALTER TABLE users
    ADD COLUMN failed_login_attempts INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN locked_until TIMESTAMPTZ,
    ADD CONSTRAINT chk_users_failed_login_attempts CHECK (failed_login_attempts >= 0);

ALTER TABLE roles
    DROP CONSTRAINT chk_roles_name,
    ADD CONSTRAINT chk_roles_name CHECK (name IN ('CUSTOMER', 'LOAN_OFFICER', 'APPROVER', 'ADMIN'));

INSERT INTO roles (name, description)
VALUES
    ('CUSTOMER', 'Borrower customer role'),
    ('LOAN_OFFICER', 'Loan origination and servicing officer'),
    ('APPROVER', 'Credit underwriting and loan approver'),
    ('ADMIN', 'Platform administrator')
ON CONFLICT (name) DO NOTHING;
