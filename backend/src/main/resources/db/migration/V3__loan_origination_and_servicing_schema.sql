CREATE TABLE loan_applications (
    id                     BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    application_number     VARCHAR(40)    NOT NULL,
    customer_id            BIGINT         NOT NULL REFERENCES customers (id) ON DELETE RESTRICT,
    product_id             BIGINT         NOT NULL REFERENCES loan_products (id) ON DELETE RESTRICT,
    reviewed_by            BIGINT         REFERENCES users (id) ON DELETE RESTRICT,
    requested_amount       NUMERIC(19, 2) NOT NULL,
    tenure_months          INTEGER        NOT NULL,
    proposed_interest_rate NUMERIC(7, 4)  NOT NULL,
    purpose                VARCHAR(255)   NOT NULL,
    status                 VARCHAR(20)    NOT NULL DEFAULT 'DRAFT',
    rejection_reason       VARCHAR(500),
    submitted_at           TIMESTAMPTZ,
    decided_at             TIMESTAMPTZ,
    version                BIGINT         NOT NULL DEFAULT 0,
    created_at             TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    updated_at             TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_loan_applications_number UNIQUE (application_number),
    CONSTRAINT chk_loan_applications_amount CHECK (requested_amount > 0),
    CONSTRAINT chk_loan_applications_tenure CHECK (tenure_months > 0),
    CONSTRAINT chk_loan_applications_rate CHECK (proposed_interest_rate >= 0),
    CONSTRAINT chk_loan_applications_status CHECK (status IN ('DRAFT', 'SUBMITTED', 'UNDER_REVIEW', 'APPROVED', 'REJECTED', 'CANCELLED'))
);

CREATE TABLE loan_accounts (
    id                    BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    account_number        VARCHAR(40)    NOT NULL,
    application_id        BIGINT         NOT NULL REFERENCES loan_applications (id) ON DELETE RESTRICT,
    customer_id           BIGINT         NOT NULL REFERENCES customers (id) ON DELETE RESTRICT,
    product_id            BIGINT         NOT NULL REFERENCES loan_products (id) ON DELETE RESTRICT,
    principal_amount      NUMERIC(19, 2) NOT NULL,
    interest_rate         NUMERIC(7, 4)  NOT NULL,
    tenure_months         INTEGER        NOT NULL,
    outstanding_principal NUMERIC(19, 2) NOT NULL,
    outstanding_interest  NUMERIC(19, 2) NOT NULL DEFAULT 0.00,
    dpd                   INTEGER        NOT NULL DEFAULT 0,
    status                VARCHAR(20)    NOT NULL DEFAULT 'ACTIVE',
    disbursed_at          TIMESTAMPTZ    NOT NULL,
    next_due_date         DATE,
    closed_at             TIMESTAMPTZ,
    version               BIGINT         NOT NULL DEFAULT 0,
    created_at            TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    updated_at            TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_loan_accounts_number UNIQUE (account_number),
    CONSTRAINT uq_loan_accounts_application_id UNIQUE (application_id),
    CONSTRAINT chk_loan_accounts_principal CHECK (principal_amount > 0),
    CONSTRAINT chk_loan_accounts_rate CHECK (interest_rate >= 0),
    CONSTRAINT chk_loan_accounts_tenure CHECK (tenure_months > 0),
    CONSTRAINT chk_loan_accounts_out_principal CHECK (outstanding_principal >= 0),
    CONSTRAINT chk_loan_accounts_out_interest CHECK (outstanding_interest >= 0),
    CONSTRAINT chk_loan_accounts_dpd CHECK (dpd >= 0),
    CONSTRAINT chk_loan_accounts_status CHECK (status IN ('ACTIVE', 'DELINQUENT', 'CLOSED', 'WRITTEN_OFF'))
);

CREATE TABLE emi_schedule (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    loan_account_id    BIGINT         NOT NULL REFERENCES loan_accounts (id) ON DELETE RESTRICT,
    installment_number INTEGER        NOT NULL,
    due_date           DATE           NOT NULL,
    principal_due      NUMERIC(19, 2) NOT NULL,
    interest_due       NUMERIC(19, 2) NOT NULL,
    total_due          NUMERIC(19, 2) NOT NULL,
    principal_paid     NUMERIC(19, 2) NOT NULL DEFAULT 0.00,
    interest_paid      NUMERIC(19, 2) NOT NULL DEFAULT 0.00,
    status             VARCHAR(20)    NOT NULL DEFAULT 'PENDING',
    paid_at            TIMESTAMPTZ,
    created_at         TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    updated_at         TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_emi_schedule_account_installment UNIQUE (loan_account_id, installment_number),
    CONSTRAINT chk_emi_schedule_installment_number CHECK (installment_number > 0),
    CONSTRAINT chk_emi_schedule_principal_due CHECK (principal_due >= 0),
    CONSTRAINT chk_emi_schedule_interest_due CHECK (interest_due >= 0),
    CONSTRAINT chk_emi_schedule_total_due CHECK (total_due > 0),
    CONSTRAINT chk_emi_schedule_total_consistency CHECK (total_due = principal_due + interest_due),
    CONSTRAINT chk_emi_schedule_principal_paid CHECK (principal_paid >= 0),
    CONSTRAINT chk_emi_schedule_interest_paid CHECK (interest_paid >= 0),
    CONSTRAINT chk_emi_schedule_status CHECK (status IN ('PENDING', 'PARTIAL', 'PAID', 'OVERDUE'))
);

CREATE TABLE repayments (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    loan_account_id     BIGINT         NOT NULL REFERENCES loan_accounts (id) ON DELETE RESTRICT,
    emi_schedule_id     BIGINT         REFERENCES emi_schedule (id) ON DELETE RESTRICT,
    amount              NUMERIC(19, 2) NOT NULL,
    principal_component NUMERIC(19, 2) NOT NULL DEFAULT 0.00,
    interest_component  NUMERIC(19, 2) NOT NULL DEFAULT 0.00,
    payment_reference   VARCHAR(100)   NOT NULL,
    payment_method      VARCHAR(30)    NOT NULL,
    status              VARCHAR(20)    NOT NULL DEFAULT 'PENDING',
    paid_at             TIMESTAMPTZ    NOT NULL,
    created_at          TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_repayments_payment_reference UNIQUE (payment_reference),
    CONSTRAINT chk_repayments_amount CHECK (amount > 0),
    CONSTRAINT chk_repayments_principal_component CHECK (principal_component >= 0),
    CONSTRAINT chk_repayments_interest_component CHECK (interest_component >= 0),
    CONSTRAINT chk_repayments_method CHECK (payment_method IN ('ACH', 'BANK_TRANSFER', 'UPI', 'CARD', 'MANUAL')),
    CONSTRAINT chk_repayments_status CHECK (status IN ('PENDING', 'COMPLETED', 'FAILED', 'REVERSED'))
);

CREATE INDEX idx_loan_applications_customer_id ON loan_applications (customer_id);
CREATE INDEX idx_loan_applications_product_id ON loan_applications (product_id);
CREATE INDEX idx_loan_applications_reviewed_by ON loan_applications (reviewed_by);
CREATE INDEX idx_loan_applications_status_created_at ON loan_applications (status, created_at);

CREATE INDEX idx_loan_accounts_customer_id ON loan_accounts (customer_id);
CREATE INDEX idx_loan_accounts_product_id ON loan_accounts (product_id);
CREATE INDEX idx_loan_accounts_status ON loan_accounts (status);
CREATE INDEX idx_loan_accounts_next_due_date ON loan_accounts (next_due_date);
CREATE INDEX idx_loan_accounts_status_next_due_date ON loan_accounts (status, next_due_date);

CREATE INDEX idx_emi_schedule_loan_account_id ON emi_schedule (loan_account_id);
CREATE INDEX idx_emi_schedule_due_date ON emi_schedule (due_date);
CREATE INDEX idx_emi_schedule_status_due_date ON emi_schedule (status, due_date);

CREATE INDEX idx_repayments_loan_account_id ON repayments (loan_account_id);
CREATE INDEX idx_repayments_emi_schedule_id ON repayments (emi_schedule_id);
CREATE INDEX idx_repayments_status ON repayments (status);
CREATE INDEX idx_repayments_loan_account_paid_at ON repayments (loan_account_id, paid_at);
