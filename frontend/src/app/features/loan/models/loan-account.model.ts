export type LoanAccountStatus = 'ACTIVE' | 'DELINQUENT' | 'CLOSED' | 'WRITTEN_OFF';

export type EmiInstallmentStatus = 'PENDING' | 'PARTIAL' | 'PAID' | 'OVERDUE';

export type PaymentMethod = 'ACH' | 'BANK_TRANSFER' | 'UPI' | 'CARD' | 'MANUAL';

export type RepaymentStatus = 'PENDING' | 'COMPLETED' | 'FAILED' | 'REVERSED';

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
  dpd: number;
  status: LoanAccountStatus;
  disbursedAt: string;
  nextDueDate: string | null;
  closedAt: string | null;
  version: number;
  createdAt: string;
  updatedAt: string;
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
}

export interface RepaymentResponse {
  id: number;
  loanAccountId: number;
  amount: number;
  principalComponent: number;
  interestComponent: number;
  paymentReference: string;
  paymentMethod: PaymentMethod;
  status: RepaymentStatus;
  outstandingPrincipal: number;
  outstandingInterest: number;
  accountStatus: LoanAccountStatus;
  paidAt: string;
}
