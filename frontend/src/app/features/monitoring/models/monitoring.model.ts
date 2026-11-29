import { LoanAccountStatus } from '../../loan/models/loan-account.model';

export type OverdueClassification = 'STANDARD' | 'SMA_0' | 'SMA_1' | 'SMA_2' | 'NPA';

export interface MonitoringSummary {
  totalAccounts: number;
  totalOutstanding: number;
  overdueAmount: number;
  npaCount: number;
  npaPercentage: number;
}

export interface BucketMetric {
  classification: OverdueClassification;
  accountCount: number;
  outstandingAmount: number;
}

export interface RiskyAccount {
  riskRank: number;
  loanAccountId: number;
  accountNumber: string;
  customerId: number;
  dpd: number;
  classification: OverdueClassification;
  status: LoanAccountStatus;
  totalOutstanding: number;
  overdueAmount: number;
  nextDueDate: string | null;
}
