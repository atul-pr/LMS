export type LoanAccountStatus = 'ACTIVE' | 'DELINQUENT' | 'CLOSED' | 'WRITTEN_OFF';

export type EmiInstallmentStatus = 'PENDING' | 'PARTIAL' | 'PAID' | 'OVERDUE';

export type PaymentMethod = 'ACH' | 'BANK_TRANSFER' | 'UPI' | 'CARD' | 'MANUAL';

export type RepaymentStatus = 'PENDING' | 'COMPLETED' | 'FAILED' | 'REVERSED';

export type RepaymentMode =
  | 'REGULAR'
  | 'FORECLOSURE'
  | 'PART_PREPAYMENT_REDUCE_EMI'
  | 'PART_PREPAYMENT_REDUCE_TENURE';

export interface LoanAccount {
  id: number;
  accountNumber: string;
  applicationId: number;
  customerId: number;
  productId: number;
  principalAmount: number;
  interestRate: number;
  tenureMonths: number;
  outstandingPrincipal: number;
  outstandingInterest: number;
  accruedPenalty?: number;
  dpd: number;
  classification?: string;
  status: LoanAccountStatus;
  disbursedAt: string;
  nextDueDate: string | null;
  closedAt: string | null;
  writeOffReason?: string | null;
  writtenOffAt?: string | null;
  version: number;
  createdAt: string;
  updatedAt: string;
}

export interface ForeclosureQuote {
  loanAccountId: number;
  accountNumber: string;
  quoteDate: string;
  outstandingPrincipal: number;
  accruedInterestDue: number;
  accruedPenaltyDue: number;
  totalPayoffAmount: number;
}

export interface EmiScheduleItem {
  id: number;
  installmentNumber: number;
  dueDate: string;
  principalDue: number;
  interestDue: number;
  totalDue: number;
  principalPaid: number;
  interestPaid: number;
  status: EmiInstallmentStatus;
  paidAt: string | null;
}

export interface CreateRepaymentRequest {
  amount: number;
  paymentMethod: PaymentMethod;
  mode?: RepaymentMode;
}

export interface RepaymentResponse {
  id: number;
  loanAccountId: number;
  amount: number;
  principalComponent: number;
  interestComponent: number;
  penaltyComponent?: number;
  mode?: RepaymentMode;
  paymentReference: string;
  paymentMethod: PaymentMethod;
  status: RepaymentStatus;
  outstandingPrincipal: number;
  outstandingInterest: number;
  accruedPenalty?: number;
  accountStatus: LoanAccountStatus;
  paidAt: string;
}
