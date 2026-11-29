import { TestBed } from '@angular/core/testing';
import { MatSnackBar } from '@angular/material/snack-bar';
import { Router, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { LoanApplication } from '../../models/loan-application.model';
import { LoanProduct } from '../../models/loan-product.model';
import { LoanApplicationService } from '../../services/loan-application.service';
import { LoanProductService } from '../../services/loan-product.service';
import { LoanApplyPageComponent } from './loan-apply.page';

describe('LoanApplyPageComponent', () => {
  const sampleProduct: LoanProduct = {
    id: 1,
    code: 'PL-STD',
    name: 'Personal Loan Standard',
    minAmount: 10000,
    maxAmount: 500000,
    interestRate: 12.5,
    processingFeeRate: 1.5,
    minTenureMonths: 6,
    maxTenureMonths: 60,
    status: 'ACTIVE',
  };

  const savedDraft: LoanApplication = {
    id: 55,
    applicationNumber: 'APP-0001',
    customerId: 11,
    productId: 1,
    productCode: 'PL-STD',
    productName: 'Personal Loan Standard',
    requestedAmount: 50000,
    tenureMonths: 12,
    proposedInterestRate: 12.5,
    purpose: 'Home renovation',
    status: 'DRAFT',
    reviewedBy: null,
    reviewerId: null,
    approverId: null,
    kycResult: null,
    creditScore: null,
    rejectionReason: null,
    submittedAt: null,
    decidedAt: null,
    version: 0,
    createdAt: '2026-11-29T12:00:00Z',
    updatedAt: '2026-11-29T12:00:00Z',
  };

  const createDraftSpy = vi.fn();
  const updateDraftSpy = vi.fn();
  const submitSpy = vi.fn();

  beforeEach(async () => {
    createDraftSpy.mockReset();
    updateDraftSpy.mockReset();
    submitSpy.mockReset();

    await TestBed.configureTestingModule({
      imports: [LoanApplyPageComponent],
      providers: [
        provideRouter([]),
        { provide: MatSnackBar, useValue: { open: vi.fn() } },
        {
          provide: LoanProductService,
          useValue: { listActiveProducts: () => of([sampleProduct]) },
        },
        {
          provide: LoanApplicationService,
          useValue: {
            createDraft: createDraftSpy,
            updateDraft: updateDraftSpy,
            submit: submitSpy,
            getById: () => of(savedDraft),
          },
        },
      ],
    }).compileComponents();
  });

  it('applies selected product min/max amount and tenure validators', () => {
    const fixture = TestBed.createComponent(LoanApplyPageComponent);
    const component = fixture.componentInstance;
    fixture.detectChanges();

    component['form'].patchValue({
      productId: 1,
      requestedAmount: 500,
      tenureMonths: 72,
      purpose: 'Invalid limits',
    });

    expect(component['form'].controls.requestedAmount.hasError('min')).toBe(true);
    expect(component['form'].controls.tenureMonths.hasError('max')).toBe(true);
    expect(component['form'].invalid).toBe(true);
  });

  it('saves draft and submits cleanly', () => {
    const fixture = TestBed.createComponent(LoanApplyPageComponent);
    const component = fixture.componentInstance;
    const router = TestBed.inject(Router);
    const navigateSpy = vi.spyOn(router, 'navigate').mockResolvedValue(true);

    createDraftSpy.mockReturnValue(of(savedDraft));
    submitSpy.mockReturnValue(of({ ...savedDraft, status: 'SUBMITTED' }));
    fixture.detectChanges();

    component['form'].patchValue({
      productId: 1,
      requestedAmount: 50000,
      tenureMonths: 12,
      purpose: 'Home renovation',
    });

    component.saveDraft();
    expect(createDraftSpy).toHaveBeenCalledTimes(1);

    component.submitApplication();
    expect(submitSpy).toHaveBeenCalledWith(55);
    expect(navigateSpy).toHaveBeenCalledWith(['/origination/applications']);
  });
});
