import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { MatSnackBar } from '@angular/material/snack-bar';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { Subject, of, throwError } from 'rxjs';
import { AuthService } from '../../../../core/auth/auth.service';
import { EmiScheduleItem, LoanAccount, RepaymentResponse } from '../../models/loan-account.model';
import { LoanService } from '../../services/loan.service';
import { LoanAccountPageComponent } from './loan-account.page';

describe('LoanAccountPageComponent', () => {
  function buildAccount(
    status: LoanAccount['status'] = 'ACTIVE',
    classification = 'STANDARD'
  ): LoanAccount {
    return {
      id: 77,
      accountNumber: 'LN-100077',
      applicationId: 55,
      customerId: 11,
      productId: 1,
      principalAmount: 1000,
      interestRate: 12,
      tenureMonths: 2,
      outstandingPrincipal: status === 'CLOSED' ? 0 : 600,
      outstandingInterest: status === 'CLOSED' ? 0 : 80,
      accruedPenalty: 15,
      dpd: status === 'DELINQUENT' ? 95 : 0,
      classification,
      status,
      disbursedAt: '2026-11-29T12:00:00Z',
      nextDueDate: status === 'CLOSED' ? null : '2027-01-29',
      closedAt: status === 'CLOSED' ? '2026-12-29T12:00:00Z' : null,
      version: 1,
      createdAt: '2026-11-29T12:00:00Z',
      updatedAt: '2026-11-29T12:00:00Z',
    };
  }

  const scheduleRows: EmiScheduleItem[] = [
    {
      id: 1,
      installmentNumber: 1,
      dueDate: '2026-12-29',
      principalDue: 500,
      interestDue: 100,
      totalDue: 600,
      principalPaid: 400,
      interestPaid: 100,
      status: 'PARTIAL',
      paidAt: null,
    },
    {
      id: 2,
      installmentNumber: 2,
      dueDate: '2027-01-29',
      principalDue: 500,
      interestDue: 80,
      totalDue: 580,
      principalPaid: 0,
      interestPaid: 0,
      status: 'PENDING',
      paidAt: null,
    },
  ];

  async function setup(options?: {
    status?: LoanAccount['status'];
    classification?: string;
    isAdmin?: boolean;
    schedule?: EmiScheduleItem[];
    postRepayment?: ReturnType<typeof vi.fn>;
    writeOffAccount?: ReturnType<typeof vi.fn>;
  }) {
    let keyCounter = 0;
    const postRepaymentSpy =
      options?.postRepayment ??
      vi.fn(() =>
        of({
          id: 901,
          loanAccountId: 77,
          amount: 100,
          principalComponent: 100,
          interestComponent: 0,
          paymentReference: 'PAY-901',
          paymentMethod: 'UPI',
          status: 'COMPLETED',
          outstandingPrincipal: 500,
          outstandingInterest: 80,
          accountStatus: 'ACTIVE',
          paidAt: '2026-11-29T12:30:00Z',
        } satisfies RepaymentResponse)
      );

    await TestBed.configureTestingModule({
      imports: [LoanAccountPageComponent],
      providers: [
        provideRouter([]),
        {
          provide: ActivatedRoute,
          useValue: { snapshot: { paramMap: convertToParamMap({ id: '77' }) } },
        },
        { provide: MatSnackBar, useValue: { open: vi.fn() } },
        {
          provide: AuthService,
          useValue: {
            homeRouteForCurrentUser: () => '/home/customer',
            hasAnyRole: (roles: readonly string[]) => Boolean(options?.isAdmin && roles.includes('ADMIN')),
          },
        },
        {
          provide: LoanService,
          useValue: {
            getAccount: () => of(buildAccount(options?.status ?? 'ACTIVE', options?.classification ?? 'STANDARD')),
            getSchedule: () => of(options?.schedule ?? scheduleRows),
            getForeclosureQuote: () =>
              of({
                loanAccountId: 77,
                accountNumber: 'LN-100077',
                quoteDate: '2026-12-01',
                outstandingPrincipal: 600,
                accruedInterestDue: 40,
                accruedPenaltyDue: 15,
                totalPayoffAmount: 655,
              }),
            writeOffAccount:
              options?.writeOffAccount ??
              vi.fn(() => of(buildAccount('WRITTEN_OFF', 'NPA'))),
            postRepayment: postRepaymentSpy,
            createIdempotencyKey: () => `rep-key-${++keyCounter}`,
          },
        },
      ],
    }).compileComponents();

    const fixture = TestBed.createComponent(LoanAccountPageComponent);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    return { fixture, postRepaymentSpy };
  }

  it('renders balance summary and EMI schedule table with installment status chips', async () => {
    const { fixture } = await setup();
    const el = fixture.nativeElement as HTMLElement;
    const text = el.textContent ?? '';

    expect(text).toContain('LN-100077');
    expect(text).toContain('600.00');
    expect(text).toContain('80.00');
    expect(text).toContain('PARTIAL');
    expect(text).toContain('PENDING');
    expect(el.querySelectorAll('tr.mat-mdc-row').length).toBe(2);
  });

  it('generates one Idempotency-Key per attempt, disables button while loading, and reuses the key on retry', async () => {
    const firstAttempt$ = new Subject<RepaymentResponse>();
    const postRepaymentSpy = vi.fn().mockReturnValueOnce(firstAttempt$.asObservable());
    const { fixture } = await setup({ postRepayment: postRepaymentSpy });

    const component = fixture.componentInstance as unknown as {
      repaymentForm: { controls: { amount: { setValue: (v: number) => void } } };
      submitRepayment: () => void;
    };

    component.repaymentForm.controls.amount.setValue(100);
    fixture.detectChanges();

    component.submitRepayment();
    fixture.detectChanges();

    const submitButton = fixture.nativeElement.querySelector(
      'button[type="submit"]'
    ) as HTMLButtonElement;
    expect(submitButton.disabled).toBe(true);
    expect(postRepaymentSpy).toHaveBeenCalledTimes(1);
    expect(postRepaymentSpy.mock.calls[0][2]).toBe('rep-key-1');

    // Simulate network/server failure so user retries with the exact same payload
    firstAttempt$.error(new HttpErrorResponse({ status: 503 }));
    fixture.detectChanges();
    expect(submitButton.disabled).toBe(false);
    expect(submitButton.textContent).toContain('Retry Repayment');

    postRepaymentSpy.mockReturnValueOnce(
      of({
        id: 902,
        loanAccountId: 77,
        amount: 100,
        principalComponent: 100,
        interestComponent: 0,
        paymentReference: 'PAY-902',
        paymentMethod: 'UPI',
        status: 'COMPLETED',
        outstandingPrincipal: 500,
        outstandingInterest: 80,
        accountStatus: 'ACTIVE',
        paidAt: '2026-11-29T12:35:00Z',
      } satisfies RepaymentResponse)
    );

    component.submitRepayment();
    fixture.detectChanges();

    expect(postRepaymentSpy).toHaveBeenCalledTimes(2);
    expect(postRepaymentSpy.mock.calls[1][2]).toBe('rep-key-1');

    // A fresh payment after success generates a brand-new key
    component.repaymentForm.controls.amount.setValue(50);
    fixture.detectChanges();
    postRepaymentSpy.mockReturnValueOnce(
      of({
        id: 903,
        loanAccountId: 77,
        amount: 50,
        principalComponent: 50,
        interestComponent: 0,
        paymentReference: 'PAY-903',
        paymentMethod: 'UPI',
        status: 'COMPLETED',
        outstandingPrincipal: 450,
        outstandingInterest: 80,
        accountStatus: 'ACTIVE',
        paidAt: '2026-11-29T12:36:00Z',
      } satisfies RepaymentResponse)
    );

    component.submitRepayment();
    fixture.detectChanges();

    expect(postRepaymentSpy).toHaveBeenCalledTimes(3);
    expect(postRepaymentSpy.mock.calls[2][2]).toBe('rep-key-2');
  });

  it('hides repayment form for closed loan accounts', async () => {
    const { fixture } = await setup({ status: 'CLOSED' });
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('No further repayments can be posted');
    expect(fixture.nativeElement.querySelector('form')).toBeNull();
  });

  it('uses virtual scrolling when EMI schedule exceeds 24 installments', async () => {
    const longSchedule: EmiScheduleItem[] = Array.from({ length: 60 }, (_, idx) => ({
      id: idx + 1,
      installmentNumber: idx + 1,
      dueDate: '2027-01-29',
      principalDue: 500,
      interestDue: 50,
      totalDue: 550,
      principalPaid: 0,
      interestPaid: 0,
      status: 'PENDING',
      paidAt: null,
    }));

    const { fixture } = await setup({ schedule: longSchedule });
    const el = fixture.nativeElement as HTMLElement;

    expect(el.querySelector('cdk-virtual-scroll-viewport')).not.toBeNull();
    expect(el.querySelectorAll('.emi-virtual-row').length).toBeLessThan(60);
    expect(el.textContent).toContain('60 installments');
  });

  it('fetches foreclosure payoff quote and supports ADMIN NPA write-off', async () => {
    const writeOffSpy = vi.fn(() => of(buildAccount('WRITTEN_OFF', 'NPA')));
    const { fixture } = await setup({
      status: 'DELINQUENT',
      classification: 'NPA',
      isAdmin: true,
      writeOffAccount: writeOffSpy,
    });
    const el = fixture.nativeElement as HTMLElement;

    const comp = fixture.componentInstance;
    comp.fetchForeclosureQuote(true);
    fixture.detectChanges();

    expect(el.textContent).toContain('655.00');
    expect(el.textContent).toContain('Admin Write-Off (NPA)');

    comp['writeOffForm'].setValue({ reason: 'Unrecoverable default' });
    comp.submitWriteOff();
    fixture.detectChanges();

    expect(writeOffSpy).toHaveBeenCalledWith(77, 'Unrecoverable default');
  });

  it('downloads statement of account and repayment receipt PDFs', async () => {
    const downloadStatementSpy = vi.fn(() => of(new Blob(['%PDF-1.4'], { type: 'application/pdf' })));
    const downloadReceiptSpy = vi.fn(() => of(new Blob(['%PDF-1.4'], { type: 'application/pdf' })));
    const { fixture } = await setup();
    const loanService = TestBed.inject(LoanService) as unknown as {
      downloadStatement: ReturnType<typeof vi.fn>;
      downloadRepaymentReceipt: ReturnType<typeof vi.fn>;
    };
    loanService.downloadStatement = downloadStatementSpy;
    loanService.downloadRepaymentReceipt = downloadReceiptSpy;

    const rep: RepaymentResponse = {
      id: 901,
      loanAccountId: 77,
      amount: 600,
      principalComponent: 500,
      interestComponent: 100,
      paymentReference: 'PAY-901',
      paymentMethod: 'UPI',
      status: 'COMPLETED',
      outstandingPrincipal: 100,
      outstandingInterest: 0,
      accountStatus: 'ACTIVE',
      paidAt: '2026-12-01T00:15:00Z',
    };
    fixture.componentInstance['repayments'].set([rep]);
    fixture.detectChanges();

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Download Statement');
    expect(text).toContain('PAY-901');
    expect(text).toContain('Receipt PDF');

    fixture.componentInstance.downloadStatement();
    fixture.componentInstance.downloadRepaymentReceipt(rep);
    fixture.detectChanges();

    expect(downloadStatementSpy).toHaveBeenCalledWith(77);
    expect(downloadReceiptSpy).toHaveBeenCalledWith(77, 901);
  });
});
