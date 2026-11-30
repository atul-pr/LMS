import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { KeysetPageResponse } from '../../../../shared/models/keyset-page-response.model';
import { LoanAccount } from '../../models/loan-account.model';
import { LoanService } from '../../services/loan.service';
import { LoanAccountsListPageComponent } from './loan-accounts-list.page';

describe('LoanAccountsListPageComponent', () => {
  function account(id: number, accountNumber: string): LoanAccount {
    return {
      id,
      accountNumber,
      applicationId: 50 + id,
      customerId: 11,
      productId: 1,
      principalAmount: 50000,
      interestRate: 12,
      tenureMonths: 12,
      outstandingPrincipal: 40000,
      outstandingInterest: 500,
      dpd: 0,
      status: 'ACTIVE',
      disbursedAt: '2026-12-01T00:00:00Z',
      nextDueDate: '2027-01-01',
      closedAt: null,
      version: 1,
      createdAt: '2026-12-01T00:00:00Z',
      updatedAt: '2026-12-01T00:00:00Z',
    };
  }

  it('renders first cursor page, appends subsequent page on Load more, and resets on filter change', async () => {
    const firstPage: KeysetPageResponse<LoanAccount> = {
      content: [account(10, 'LN-0010')],
      nextCursor: 'cursor-10',
      hasNext: true,
      size: 20,
    };
    const secondPage: KeysetPageResponse<LoanAccount> = {
      content: [account(9, 'LN-0009')],
      nextCursor: null,
      hasNext: false,
      size: 20,
    };
    const filteredPage: KeysetPageResponse<LoanAccount> = {
      content: [account(7, 'LN-DELQ-7')],
      nextCursor: null,
      hasNext: false,
      size: 20,
    };

    const listCursorSpy = vi
      .fn()
      .mockReturnValueOnce(of(firstPage))
      .mockReturnValueOnce(of(secondPage))
      .mockReturnValueOnce(of(filteredPage));

    await TestBed.configureTestingModule({
      imports: [LoanAccountsListPageComponent],
      providers: [
        provideRouter([]),
        { provide: LoanService, useValue: { listAccountsCursor: listCursorSpy } },
      ],
    }).compileComponents();

    const fixture = TestBed.createComponent(LoanAccountsListPageComponent);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).toContain('LN-0010');
    expect(el.textContent).toContain('Load more');

    const loadMoreBtn = Array.from(el.querySelectorAll('button')).find((b) =>
      b.textContent?.includes('Load more')
    ) as HTMLButtonElement;
    loadMoreBtn.click();
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(listCursorSpy).toHaveBeenNthCalledWith(2, {
      status: null,
      cursor: 'cursor-10',
      size: 20,
    });
    expect(el.textContent).toContain('LN-0010');
    expect(el.textContent).toContain('LN-0009');

    fixture.componentInstance.onStatusChange('DELINQUENT');
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(listCursorSpy).toHaveBeenNthCalledWith(3, { status: 'DELINQUENT', size: 20 });
    expect(el.textContent).toContain('LN-DELQ-7');
    expect(el.textContent).not.toContain('LN-0010');
  });
});
