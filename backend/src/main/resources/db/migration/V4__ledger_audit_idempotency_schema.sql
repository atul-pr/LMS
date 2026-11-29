CREATE TABLE ledger_accounts (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code            VARCHAR(50)  NOT NULL,
    name            VARCHAR(150) NOT NULL,
    account_type    VARCHAR(20)  NOT NULL,
    loan_account_id BIGINT       REFERENCES loan_accounts (id) ON DELETE RESTRICT,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_ledger_accounts_code UNIQUE (code),
    CONSTRAINT chk_ledger_accounts_type CHECK (account_type IN ('ASSET', 'LIABILITY', 'EQUITY', 'INCOME', 'EXPENSE'))
);

CREATE TABLE ledger_entries (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    transaction_ref   VARCHAR(64)    NOT NULL,
    ledger_account_id BIGINT         NOT NULL REFERENCES ledger_accounts (id) ON DELETE RESTRICT,
    loan_account_id   BIGINT         REFERENCES loan_accounts (id) ON DELETE RESTRICT,
    repayment_id      BIGINT         REFERENCES repayments (id) ON DELETE RESTRICT,
    entry_type        VARCHAR(10)    NOT NULL,
    amount            NUMERIC(19, 2) NOT NULL,
    description       VARCHAR(255)   NOT NULL,
    entry_timestamp   TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    created_at        TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_ledger_entries_type CHECK (entry_type IN ('DEBIT', 'CREDIT')),
    CONSTRAINT chk_ledger_entries_amount CHECK (amount > 0)
);

CREATE TABLE audit_logs (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    actor_user_id BIGINT      REFERENCES users (id) ON DELETE RESTRICT,
    entity_type   VARCHAR(80) NOT NULL,
    entity_id     BIGINT      NOT NULL,
    action        VARCHAR(50) NOT NULL,
    details       JSONB,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE idempotency_keys (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    idempotency_key VARCHAR(128) NOT NULL,
    user_id         BIGINT       REFERENCES users (id) ON DELETE RESTRICT,
    request_path    VARCHAR(255) NOT NULL,
    request_hash    VARCHAR(128) NOT NULL,
    response_status INTEGER,
    response_body   TEXT,
    expires_at      TIMESTAMPTZ  NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_idempotency_keys_key UNIQUE (idempotency_key),
    CONSTRAINT chk_idempotency_keys_expiry CHECK (expires_at > created_at)
);

CREATE INDEX idx_ledger_accounts_loan_account_id ON ledger_accounts (loan_account_id);
CREATE INDEX idx_ledger_accounts_account_type ON ledger_accounts (account_type);

CREATE INDEX idx_ledger_entries_ledger_account_id ON ledger_entries (ledger_account_id);
CREATE INDEX idx_ledger_entries_loan_account_id ON ledger_entries (loan_account_id);
CREATE INDEX idx_ledger_entries_repayment_id ON ledger_entries (repayment_id);
CREATE INDEX idx_ledger_entries_transaction_ref ON ledger_entries (transaction_ref);
CREATE INDEX idx_ledger_entries_loan_account_ts ON ledger_entries (loan_account_id, entry_timestamp);

CREATE INDEX idx_audit_logs_actor_user_id ON audit_logs (actor_user_id);
CREATE INDEX idx_audit_logs_entity_created_at ON audit_logs (entity_type, entity_id, created_at);

CREATE INDEX idx_idempotency_keys_user_id ON idempotency_keys (user_id);
CREATE INDEX idx_idempotency_keys_expires_at ON idempotency_keys (expires_at);
