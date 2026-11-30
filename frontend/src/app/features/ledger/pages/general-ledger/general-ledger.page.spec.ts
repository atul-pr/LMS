import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { PagedResponse } from '../../../../shared/models/paged-response.model';
import { LedgerEntry, TrialBalanceResponse } from '../../models/ledger.model';
import { LedgerService } from '../../services/ledger.service';
import { GeneralLedgerPageComponent } from './general-ledger.page';

describe('GeneralLedgerPageComponent', () => {
  const trialBalance: TrialBalanceResponse = {
    fromDate: null,
    toDate: null,
    totalDebits: 115000,
    totalCredits: 115000,
    balanced: true,
    variance: 0,
    accounts: [
      {
        accountId: 1,
        code: 'CASH',
        name: 'Cash Control',
        accountType: 'ASSET',
        loanAccountId: null,
        debitTotal: 15000,
        creditTotal: 100000,
        netBalance: -85000,
        normalSide: 'DEBIT',
      },
      {
        accountId: 2,
        code: 'LOAN_RECEIVABLE',
        name: 'Loan Receivable',
        accountType: 'ASSET',
        loanAccountId: null,
        debitTotal: 100000,
        creditTotal: 14000,
        netBalance: 86000,
        normalSide: 'DEBIT',
      },
      {
        accountId: 3,
        code: 'INTEREST_INCOME',
        name: 'Interest Income',
        accountType: 'INCOME',
        loanAccountId: null,
        debitTotal: 0,
        creditTotal: 1000,
        netBalance: 1000,
        normalSide: 'CREDIT',
      },
    ],
  };

  const entriesPage: PagedResponse<LedgerEntry> = {
    content: [
      {
        id: 10,
        transactionRef: 'DISB-100',
        accountId: 2,
        accountCode: 'LOAN_RECEIVABLE',
        accountName: 'Loan Receivable',
        accountType: 'ASSET',
        loanAccountId: 77,
        repaymentId: null,
        entryType: 'DEBIT',
        amount: 100000,
        description: 'DEBIT DISB-100',
        entryTimestamp: '2026-12-01T00:15:00Z',
      },
    ],
    page: 0,
    size: 25,
    totalElements: 1,
    totalPages: 1,
    first: true,
    last: true,
  };

  it('renders trial balance verification, account rows, and filtered journal entries', async () => {
    const getTrialBalanceSpy = vi.fn(() => of(trialBalance));
    const listEntriesSpy = vi.fn(() => of(entriesPage));

    await TestBed.configureTestingModule({
      imports: [GeneralLedgerPageComponent],
      providers: [
        {
          provide: LedgerService,
          useValue: {
            getTrialBalance: getTrialBalanceSpy,
            listEntries: listEntriesSpy,
          },
        },
      ],
    }).compileComponents();

    const fixture = TestBed.createComponent(GeneralLedgerPageComponent);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('BALANCED (0.00)');
    expect(text).toContain('CASH');
    expect(text).toContain('LOAN_RECEIVABLE');
    expect(text).toContain('INTEREST_INCOME');
    expect(text).toContain('DISB-100');

    fixture.componentInstance.filterByAccount('CASH');
    fixture.detectChanges();

    expect(listEntriesSpy).toHaveBeenLastCalledWith(
      expect.objectContaining({ accountCode: 'CASH', page: 0, size: 25 })
    );
  });
});
