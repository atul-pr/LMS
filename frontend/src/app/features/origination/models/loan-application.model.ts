export type LoanStatus =
  | 'DRAFT'
  | 'SUBMITTED'
  | 'UNDER_REVIEW'
  | 'APPROVED'
  | 'REJECTED'
  | 'DISBURSED'
  | 'CANCELLED';

export interface LoanApplication {
  id: number;
  applicationNumber: string;
  customerId: number;
  productId: number;
  productCode: string;
  productName: string;
  requestedAmount: number;
  tenureMonths: number;
  proposedInterestRate: number;
  purpose: string;
  status: LoanStatus;
  reviewedBy: number | null;
  reviewerId: number | null;
  approverId: number | null;
  kycResult: string | null;
  creditScore: number | null;
  rejectionReason: string | null;
  submittedAt: string | null;
  decidedAt: string | null;
  version: number;
  createdAt: string;
  updatedAt: string;
}

export interface CreateLoanApplicationDraftRequest {
  productId: number;
  requestedAmount: number;
  tenureMonths: number;
  purpose: string;
}

export interface UpdateLoanApplicationDraftRequest extends CreateLoanApplicationDraftRequest {
  version: number | null;
}
