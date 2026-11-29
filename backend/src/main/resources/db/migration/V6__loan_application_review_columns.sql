ALTER TABLE loan_applications
    ADD COLUMN reviewer_id  BIGINT REFERENCES users (id) ON DELETE RESTRICT,
    ADD COLUMN approver_id  BIGINT REFERENCES users (id) ON DELETE RESTRICT,
    ADD COLUMN kyc_result   VARCHAR(20),
    ADD COLUMN credit_score INTEGER,
    ADD CONSTRAINT chk_loan_applications_kyc_result CHECK (kyc_result IS NULL OR kyc_result IN ('VERIFIED', 'REJECTED')),
    ADD CONSTRAINT chk_loan_applications_credit_score CHECK (credit_score IS NULL OR credit_score BETWEEN 300 AND 900);

CREATE INDEX idx_loan_applications_reviewer_id ON loan_applications (reviewer_id);
CREATE INDEX idx_loan_applications_approver_id ON loan_applications (approver_id);
