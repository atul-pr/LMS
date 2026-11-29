CREATE TABLE customers (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id            BIGINT         NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    full_name          VARCHAR(150)   NOT NULL,
    email              VARCHAR(255)   NOT NULL,
    phone              VARCHAR(20)    NOT NULL,
    national_id_masked VARCHAR(32)    NOT NULL,
    date_of_birth      DATE           NOT NULL,
    monthly_income     NUMERIC(19, 2) NOT NULL,
    credit_score       INTEGER,
    kyc_status         VARCHAR(20)    NOT NULL DEFAULT 'PENDING',
    created_at         TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    updated_at         TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_customers_user_id UNIQUE (user_id),
    CONSTRAINT uq_customers_email UNIQUE (email),
    CONSTRAINT chk_customers_monthly_income CHECK (monthly_income >= 0),
    CONSTRAINT chk_customers_credit_score CHECK (credit_score IS NULL OR credit_score BETWEEN 300 AND 900),
    CONSTRAINT chk_customers_kyc_status CHECK (kyc_status IN ('PENDING', 'VERIFIED', 'REJECTED'))
);

CREATE TABLE loan_products (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code                VARCHAR(50)    NOT NULL,
    name                VARCHAR(150)   NOT NULL,
    min_amount          NUMERIC(19, 2) NOT NULL,
    max_amount          NUMERIC(19, 2) NOT NULL,
    interest_rate       NUMERIC(7, 4)  NOT NULL,
    processing_fee_rate NUMERIC(7, 4)  NOT NULL DEFAULT 0.0000,
    min_tenure_months   INTEGER        NOT NULL,
    max_tenure_months   INTEGER        NOT NULL,
    status              VARCHAR(20)    NOT NULL DEFAULT 'ACTIVE',
    created_at          TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_loan_products_code UNIQUE (code),
    CONSTRAINT chk_loan_products_min_amount CHECK (min_amount > 0),
    CONSTRAINT chk_loan_products_max_amount CHECK (max_amount >= min_amount),
    CONSTRAINT chk_loan_products_interest_rate CHECK (interest_rate >= 0),
    CONSTRAINT chk_loan_products_fee_rate CHECK (processing_fee_rate >= 0),
    CONSTRAINT chk_loan_products_min_tenure CHECK (min_tenure_months > 0),
    CONSTRAINT chk_loan_products_max_tenure CHECK (max_tenure_months >= min_tenure_months),
    CONSTRAINT chk_loan_products_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

CREATE INDEX idx_customers_kyc_status ON customers (kyc_status);
CREATE INDEX idx_loan_products_status ON loan_products (status);
