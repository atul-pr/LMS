import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { Subject, of } from 'rxjs';
import { RoleName } from '../../../../core/auth/auth.models';
import { AuthService } from '../../../../core/auth/auth.service';
import { LoanService } from '../../../loan/services/loan.service';
import { AuditLogEntry } from '../../models/audit-log.model';
import { LoanApplication, LoanStatus } from '../../models/loan-application.model';
import { LoanApplicationService } from '../../services/loan-application.service';
import { ApplicationDetailPageComponent } from './application-detail.page';

describe('ApplicationDetailPageComponent', () => {
  function buildApp(status: LoanStatus): LoanApplication {
    return {
      id: 55,
      applicationNumber: 'APP-0055',
      customerId: 11,
      productId: 1,
      productCode: 'PL-STD',
      productName: 'Personal Loan Standard',
      requestedAmount: 50000,
      tenureMonths: 12,
      proposedInterestRate: 12.5,
      purpose: 'Home renovation',
      status,
      reviewedBy: status === 'UNDER_REVIEW' ? 201 : null,
      reviewerId: status === 'UNDER_REVIEW' ? 201 : null,
      approverId: null,
      kycResult: status === 'UNDER_REVIEW' ? 'VERIFIED' : null,
      creditScore: status === 'UNDER_REVIEW' ? 785 : null,
      rejectionReason: null,
      submittedAt: status !== 'DRAFT' ? '2026-11-29T12:05:00Z' : null,
      decidedAt: null,
      version: 1,
      createdAt: '2026-11-29T12:00:00Z',
      updatedAt: '2026-11-29T12:05:00Z',
    };
  }

  const timeline: AuditLogEntry[] = [
    {
      id: 1,
      actorUserId: 101,
      entityType: 'LOAN_APPLICATION',
      entityId: 55,
      action: 'SUBMIT',
      oldValue: 'DRAFT',
      newValue: 'SUBMITTED',
      createdAt: '2026-11-29T12:05:00Z',
    },
  ];

  async function setup(
    roles: RoleName[],
    status: LoanStatus,
    submitSpy = vi.fn(() => of(buildApp('SUBMITTED'))),
    disburseSpy = vi.fn(() => of({ id: 77, accountNumber: 'LN-0077' }))
  ) {
    await TestBed.configureTestingModule({
      imports: [ApplicationDetailPageComponent],
      providers: [
        provideRouter([]),
        {
          provide: ActivatedRoute,
          useValue: { snapshot: { paramMap: convertToParamMap({ id: '55' }) } },
        },
        { provide: MatSnackBar, useValue: { open: vi.fn() } },
        { provide: MatDialog, useValue: { open: vi.fn() } },
        {
          provide: AuthService,
          useValue: {
            hasAnyRole: (allowed: readonly RoleName[]) => allowed.some((r) => roles.includes(r)),
            homeRouteForCurrentUser: () => '/home/customer',
          },
        },
        {
          provide: LoanApplicationService,
          useValue: {
            getById: () => of(buildApp(status)),
            getHistory: () => of(timeline),
            submit: submitSpy,
            startReview: () => of(buildApp('UNDER_REVIEW')),
            approve: () => of(buildApp('APPROVED')),
            reject: () => of(buildApp('REJECTED')),
          },
        },
        {
          provide: LoanService,
          useValue: {
            disburse: disburseSpy,
          },
        },
      ],
    }).compileComponents();

    const fixture = TestBed.createComponent(ApplicationDetailPageComponent);
    fixture.detectChanges();
    await fixture.whenStable();
    return fixture;
  }

  it('shows role and status matching actions and renders audit timeline', async () => {
    const officerFixture = await setup(['LOAN_OFFICER'], 'SUBMITTED');
    const officerText = (officerFixture.nativeElement as HTMLElement).textContent ?? '';
    expect(officerText).toContain('Start Review');
    expect(officerText).toContain('SUBMIT');
    expect(officerText).not.toContain('Approve');
    expect(officerText).not.toContain('Submit Application');
  });

  it('shows Approve and Reject only for APPROVER on UNDER_REVIEW', async () => {
    const approverFixture = await setup(['APPROVER'], 'UNDER_REVIEW');
    const text = (approverFixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Approve');
    expect(text).toContain('Reject');
    expect(text).not.toContain('Start Review');
  });

  it('prevents double-clicking while an action request is in flight', async () => {
    const pending$ = new Subject<LoanApplication>();
    const submitSpy = vi.fn(() => pending$.asObservable());
    const fixture = await setup(['CUSTOMER'], 'DRAFT', submitSpy);

    fixture.componentInstance.submitApplication();
    fixture.detectChanges();
    fixture.componentInstance.submitApplication();

    expect(submitSpy).toHaveBeenCalledTimes(1);
    const submitBtn = (fixture.nativeElement as HTMLElement).querySelector(
      'button[color="primary"]'
    ) as HTMLButtonElement;
    expect(submitBtn.disabled).toBe(true);

    pending$.next(buildApp('SUBMITTED'));
    pending$.complete();
    fixture.detectChanges();
    expect(fixture.componentInstance['actionInProgress']()).toBe(false);
  });

  it('shows Disburse button on APPROVED applications for officer and approver and navigates on success', async () => {
    const disburseSpy = vi.fn(() => of({ id: 77, accountNumber: 'LN-0077' }));
    const approverFixture = await setup(['APPROVER'], 'APPROVED', undefined, disburseSpy);
    const router = TestBed.inject(Router);
    const navigateSpy = vi.spyOn(router, 'navigate').mockResolvedValue(true);

    const text = (approverFixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Disburse');

    approverFixture.componentInstance.disburseApplication();
    approverFixture.detectChanges();

    expect(disburseSpy).toHaveBeenCalledWith(55);
    expect(navigateSpy).toHaveBeenCalledWith(['/loan/accounts', 77]);
  });

  it('allows downloading sanction letter on APPROVED applications', async () => {
    const downloadSpy = vi.fn(() => of(new Blob(['%PDF-1.4'], { type: 'application/pdf' })));
    const fixture = await setup(['CUSTOMER'], 'APPROVED');
    const appService = TestBed.inject(LoanApplicationService) as unknown as {
      downloadSanctionLetter: ReturnType<typeof vi.fn>;
    };
    appService.downloadSanctionLetter = downloadSpy;

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Download Sanction Letter');

    fixture.componentInstance.downloadSanctionLetter();
    fixture.detectChanges();

    expect(downloadSpy).toHaveBeenCalledWith(55);
  });

  it('cancels SUBMITTED application after dialog confirmation', async () => {
    const cancelSpy = vi.fn(() => of(buildApp('CANCELLED')));
    const fixture = await setup(['CUSTOMER'], 'SUBMITTED');
    const dialog = TestBed.inject(MatDialog) as unknown as { open: ReturnType<typeof vi.fn> };
    dialog.open.mockReturnValue({ afterClosed: () => of(true) });
    const appService = TestBed.inject(LoanApplicationService) as unknown as {
      cancel: ReturnType<typeof vi.fn>;
    };
    appService.cancel = cancelSpy;

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Cancel Application');

    fixture.componentInstance.cancelApplication();
    fixture.detectChanges();

    expect(dialog.open).toHaveBeenCalled();
    expect(cancelSpy).toHaveBeenCalledWith(55);
  });
});
