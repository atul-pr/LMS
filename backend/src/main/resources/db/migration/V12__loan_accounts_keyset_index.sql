CREATE INDEX idx_loan_accounts_created_id
    ON loan_accounts (created_at DESC, id DESC);
