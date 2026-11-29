import { TestBed } from '@angular/core/testing';
import { MatSnackBar } from '@angular/material/snack-bar';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { LoanApplication } from '../../models/loan-application.model';
import { LoanApplicationService } from '../../services/loan-application.service';
import { OfficerApplicationDetailPageComponent } from './officer-application-detail.page';

describe('OfficerApplicationDetailPageComponent', () => {
  const submittedApp: LoanApplication = {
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
    status: 'SUBMITTED',
    reviewedBy: null,
    reviewerId: null,
    approverId: null,
    kycResult: null,
    creditScore: null,
    rejectionReason: null,
    submittedAt: '2026-11-29T12:05:00Z',
    decidedAt: null,
    version: 1,
    createdAt: '2026-11-29T12:00:00Z',
    updatedAt: '2026-11-29T12:05:00Z',
  };

  it('runs startReview and displays KYC and credit score results', async () => {
    const underReviewApp: LoanApplication = {
      ...submittedApp,
      status: 'UNDER_REVIEW',
      reviewerId: 201,
      kycResult: 'VERIFIED',
      creditScore: 785,
      version: 2,
    };

    const startReviewSpy = vi.fn(() => of(underReviewApp));

    await TestBed.configureTestingModule({
      imports: [OfficerApplicationDetailPageComponent],
      providers: [
        provideRouter([]),
        {
          provide: ActivatedRoute,
          useValue: { snapshot: { paramMap: convertToParamMap({ id: '55' }) } },
        },
        { provide: MatSnackBar, useValue: { open: vi.fn() } },
        {
          provide: LoanApplicationService,
          useValue: {
            getById: () => of(submittedApp),
            getHistory: () => of([]),
            startReview: startReviewSpy,
          },
        },
      ],
    }).compileComponents();

    const fixture = TestBed.createComponent(OfficerApplicationDetailPageComponent);
    fixture.detectChanges();
    await fixture.whenStable();

    fixture.componentInstance.startReview();
    fixture.detectChanges();
    await fixture.whenStable();

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(startReviewSpy).toHaveBeenCalledWith(55);
    expect(text).toContain('UNDER_REVIEW');
    expect(text).toContain('VERIFIED');
    expect(text).toContain('785');
  });
});
