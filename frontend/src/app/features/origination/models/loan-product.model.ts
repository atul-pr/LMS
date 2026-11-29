export type LoanProductStatus = 'ACTIVE' | 'INACTIVE';

export interface LoanProduct {
  id: number;
  code: string;
  name: string;
  minAmount: number;
  maxAmount: number;
  interestRate: number;
  processingFeeRate: number;
  minTenureMonths: number;
  maxTenureMonths: number;
  status: LoanProductStatus;
}
