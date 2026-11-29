-- Benchmark queries for the 3 slowest operational paths (before and after V11 indexes).
-- Run against PostgreSQL 16 after seeding 100,000 loan_accounts and 1,000,000 emi_schedule rows.

ANALYZE loan_accounts;
ANALYZE emi_schedule;
ANALYZE loan_applications;

\echo '=== 1a. Loan List Query (customer paginated newest first) ==='
EXPLAIN (ANALYZE, BUFFERS)
SELECT id, account_number, application_id, customer_id, product_id,
       outstanding_principal, outstanding_interest, dpd, classification, status, created_at
FROM loan_accounts
WHERE customer_id = 10
ORDER BY created_at DESC, id DESC
LIMIT 20 OFFSET 0;

\echo '=== 1b. Loan List Query (staff delinquent filter paginated newest first) ==='
EXPLAIN (ANALYZE, BUFFERS)
SELECT id, account_number, customer_id, status, created_at
FROM loan_accounts
WHERE status = 'DELINQUENT'
ORDER BY created_at DESC, id DESC
LIMIT 20;

\echo '=== 2. Overdue Nightly Job Query (1,000-row keyset chunk + MIN oldest unpaid due_date) ==='
EXPLAIN (ANALYZE, BUFFERS)
SELECT
    la.id AS loan_account_id,
    la.dpd AS current_dpd,
    la.status AS current_status,
    la.classification AS current_classification,
    (
        SELECT MIN(es.due_date)
        FROM emi_schedule es
        WHERE es.loan_account_id = la.id
          AND es.status <> 'PAID'
    ) AS oldest_unpaid_due_date
FROM loan_accounts la
WHERE la.status IN ('ACTIVE', 'DELINQUENT')
  AND la.id > 50000
ORDER BY la.id ASC
LIMIT 1000;

\echo '=== 3. Monitoring Summary Aggregation Query ==='
EXPLAIN (ANALYZE, BUFFERS)
WITH overdue_per_account AS (
    SELECT
        es.loan_account_id,
        COALESCE(SUM(es.total_due - es.principal_paid - es.interest_paid), 0) AS overdue_amount
    FROM emi_schedule es
    WHERE es.status <> 'PAID'
      AND es.due_date < CURRENT_DATE
    GROUP BY es.loan_account_id
)
SELECT
    COUNT(*) AS total_accounts,
    COALESCE(SUM(la.outstanding_principal + la.outstanding_interest), 0) AS total_outstanding,
    COALESCE(SUM(COALESCE(o.overdue_amount, 0)), 0) AS overdue_amount,
    COALESCE(SUM(CASE WHEN la.classification = 'NPA' THEN 1 ELSE 0 END), 0) AS npa_count
FROM loan_accounts la
LEFT JOIN overdue_per_account o ON o.loan_account_id = la.id
WHERE la.status IN ('ACTIVE', 'DELINQUENT');
