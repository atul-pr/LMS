import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { LoanApplication } from '../../models/loan-application.model';
import { DecisionDialogComponent } from './decision-dialog.component';

describe('DecisionDialogComponent', () => {
  const sampleApp: LoanApplication = {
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
    status: 'UNDER_REVIEW',
    reviewedBy: 201,
    reviewerId: 201,
    approverId: null,
    kycResult: 'VERIFIED',
    creditScore: 785,
    rejectionReason: null,
    submittedAt: '2026-11-29T12:05:00Z',
    decidedAt: null,
    version: 2,
    createdAt: '2026-11-29T12:00:00Z',
    updatedAt: '2026-11-29T12:10:00Z',
  };

  it('requires a non-blank reason when rejecting', async () => {
    const closeSpy = vi.fn();

    await TestBed.configureTestingModule({
      imports: [DecisionDialogComponent],
      providers: [
        { provide: MatDialogRef, useValue: { close: closeSpy } },
        { provide: MAT_DIALOG_DATA, useValue: { application: sampleApp, mode: 'REJECT' } },
      ],
    }).compileComponents();

    const fixture = TestBed.createComponent(DecisionDialogComponent);
    const component = fixture.componentInstance;

    component['form'].controls.reason.setValue('   ');
    component.confirm();
    expect(closeSpy).not.toHaveBeenCalled();

    component['form'].controls.reason.setValue(' Debt-to-income too high ');
    component.confirm();
    expect(closeSpy).toHaveBeenCalledWith({
      confirmed: true,
      reason: 'Debt-to-income too high',
    });
  });

  it('confirms approval without requiring a reason', async () => {
    const closeSpy = vi.fn();

    await TestBed.configureTestingModule({
      imports: [DecisionDialogComponent],
      providers: [
        { provide: MatDialogRef, useValue: { close: closeSpy } },
        { provide: MAT_DIALOG_DATA, useValue: { application: sampleApp, mode: 'APPROVE' } },
      ],
    }).compileComponents();

    const fixture = TestBed.createComponent(DecisionDialogComponent);
    fixture.componentInstance.confirm();

    expect(closeSpy).toHaveBeenCalledWith({ confirmed: true });
  });
});
