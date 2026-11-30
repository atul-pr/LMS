INSERT INTO ledger_accounts (code, name, account_type, loan_account_id)
VALUES
    ('PENALTY_RECEIVABLE', 'Penalty Receivable', 'ASSET', NULL),
    ('PENALTY_INCOME', 'Late Penalty Income', 'INCOME', NULL),
    ('WRITE_OFF_EXPENSE', 'Loan Write-Off Expense', 'EXPENSE', NULL)
ON CONFLICT (code) DO NOTHING;

ALTER TABLE loan_accounts
    ADD COLUMN accrued_penalty           NUMERIC(19, 2) NOT NULL DEFAULT 0.00,
    ADD COLUMN last_penalty_accrued_date DATE,
    ADD COLUMN write_off_reason          VARCHAR(500),
    ADD COLUMN written_off_at            TIMESTAMPTZ,
    ADD CONSTRAINT chk_loan_accounts_accrued_penalty CHECK (accrued_penalty >= 0);

ALTER TABLE repayments
    ADD COLUMN penalty_component NUMERIC(19, 2) NOT NULL DEFAULT 0.00,
    ADD COLUMN repayment_mode    VARCHAR(40)    NOT NULL DEFAULT 'REGULAR',
    ADD CONSTRAINT chk_repayments_penalty_component CHECK (penalty_component >= 0),
    ADD CONSTRAINT chk_repayments_mode CHECK (
        repayment_mode IN (
            'REGULAR',
            'FORECLOSURE',
            'PART_PREPAYMENT_REDUCE_EMI',
            'PART_PREPAYMENT_REDUCE_TENURE'
        )
    );
