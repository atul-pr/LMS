INSERT INTO ledger_accounts (code, name, account_type, loan_account_id)
VALUES ('INTEREST_INCOME', 'Loan Interest Income', 'INCOME', NULL)
ON CONFLICT (code) DO NOTHING;
