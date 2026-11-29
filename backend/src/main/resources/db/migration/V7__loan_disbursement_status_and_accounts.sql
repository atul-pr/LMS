ALTER TABLE loan_applications
    DROP CONSTRAINT chk_loan_applications_status,
    ADD CONSTRAINT chk_loan_applications_status CHECK (
        status IN ('DRAFT', 'SUBMITTED', 'UNDER_REVIEW', 'APPROVED', 'REJECTED', 'CANCELLED', 'DISBURSED')
    );

INSERT INTO ledger_accounts (code, name, account_type, loan_account_id)
VALUES
    ('LOAN_RECEIVABLE', 'Loans Receivable', 'ASSET', NULL),
    ('CASH', 'Cash Control', 'ASSET', NULL)
ON CONFLICT (code) DO NOTHING;
