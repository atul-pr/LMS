CREATE TABLE shedlock (
    name       VARCHAR(64)  NOT NULL,
    lock_until TIMESTAMPTZ  NOT NULL,
    locked_at  TIMESTAMPTZ  NOT NULL,
    locked_by  VARCHAR(255) NOT NULL,
    CONSTRAINT pk_shedlock PRIMARY KEY (name)
);

ALTER TABLE loan_accounts
    ADD COLUMN classification VARCHAR(20) NOT NULL DEFAULT 'STANDARD';

ALTER TABLE loan_accounts
    ADD CONSTRAINT chk_loan_accounts_classification
        CHECK (classification IN ('STANDARD', 'SMA_0', 'SMA_1', 'SMA_2', 'NPA'));

CREATE TABLE loan_classification_history (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    loan_account_id    BIGINT      NOT NULL REFERENCES loan_accounts (id) ON DELETE RESTRICT,
    old_classification VARCHAR(20) NOT NULL,
    new_classification VARCHAR(20) NOT NULL,
    dpd                INTEGER     NOT NULL,
    classified_date    DATE        NOT NULL,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_loan_class_hist_old CHECK (old_classification IN ('STANDARD', 'SMA_0', 'SMA_1', 'SMA_2', 'NPA')),
    CONSTRAINT chk_loan_class_hist_new CHECK (new_classification IN ('STANDARD', 'SMA_0', 'SMA_1', 'SMA_2', 'NPA')),
    CONSTRAINT chk_loan_class_hist_dpd CHECK (dpd >= 0)
);

CREATE INDEX idx_loan_classification_history_account_date
    ON loan_classification_history (loan_account_id, classified_date);

CREATE INDEX idx_loan_accounts_status_id
    ON loan_accounts (status, id);
