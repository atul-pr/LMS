-- Targeted composite, partial, and covering indexes for high-volume loan listing,
-- nightly overdue classification, and portfolio monitoring aggregations.

-- 1. Loan account list queries (customer-scoped and staff status-filtered pagination without sorts)
CREATE INDEX idx_loan_accounts_customer_created_id
    ON loan_accounts (customer_id, created_at DESC, id DESC);

CREATE INDEX idx_loan_accounts_status_created_id
    ON loan_accounts (status, created_at DESC, id DESC);

CREATE INDEX idx_loan_applications_customer_status_created
    ON loan_applications (customer_id, status, created_at DESC);

-- 2. Overdue nightly job query: oldest unpaid installment MIN(due_date) per account via Index-Only Scan
CREATE INDEX idx_emi_schedule_unpaid_account_due
    ON emi_schedule (loan_account_id, due_date)
    WHERE status <> 'PAID';

-- 3. Monitoring summary & bucket aggregations: partial covering indexes eliminating heap fetches
CREATE INDEX idx_emi_schedule_unpaid_due_include
    ON emi_schedule (due_date, loan_account_id)
    INCLUDE (total_due, principal_paid, interest_paid)
    WHERE status <> 'PAID';

CREATE INDEX idx_loan_accounts_open_summary
    ON loan_accounts (id, status, classification)
    INCLUDE (outstanding_principal, outstanding_interest)
    WHERE status IN ('ACTIVE', 'DELINQUENT');

CREATE INDEX idx_loan_accounts_open_risky
    ON loan_accounts (dpd DESC, id ASC)
    INCLUDE (account_number, customer_id, classification, status, outstanding_principal, outstanding_interest, next_due_date)
    WHERE status IN ('ACTIVE', 'DELINQUENT') AND dpd >= 1;
