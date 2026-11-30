export type LedgerAccountType = 'ASSET' | 'LIABILITY' | 'EQUITY' | 'INCOME' | 'EXPENSE';
export type LedgerEntryType = 'DEBIT' | 'CREDIT';

export interface AccountBalanceRow {
  accountId: number;
  code: string;
  name: string;
  accountType: LedgerAccountType;
  loanAccountId: number | null;
  debitTotal: number;
  creditTotal: number;
  netBalance: number;
  normalSide: LedgerEntryType;
}

export interface TrialBalanceResponse {
  fromDate: string | null;
  toDate: string | null;
  totalDebits: number;
  totalCredits: number;
  balanced: boolean;
  variance: number;
  accounts: AccountBalanceRow[];
}

export interface LedgerEntry {
  id: number;
  transactionRef: string;
  accountId: number;
  accountCode: string;
  accountName: string;
  accountType: LedgerAccountType;
  loanAccountId: number | null;
  repaymentId: number | null;
  entryType: LedgerEntryType;
  amount: number;
  description: string;
  entryTimestamp: string;
}

export interface LedgerEntriesQuery {
  from?: string | null;
  to?: string | null;
  accountCode?: string | null;
  loanAccountId?: number | null;
  transactionRef?: string | null;
  page?: number;
  size?: number;
}
