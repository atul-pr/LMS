import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { PagedResponse } from '../../../../shared/models/paged-response.model';
import { LoanApplication } from '../../models/loan-application.model';
import { LoanApplicationService } from '../../services/loan-application.service';
import { MyApplicationsPageComponent } from './my-applications.page';

describe('MyApplicationsPageComponent', () => {
  const sampleApp: LoanApplication = {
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

  it('renders paginated applications table with status chip and cancels after dialog confirmation', async () => {
    const cancelSpy = vi.fn(() => of({ ...sampleApp, status: 'CANCELLED' as const }));
    const dialogOpenSpy = vi.fn(() => ({ afterClosed: () => of(true) }));
    const paged: PagedResponse<LoanApplication> = {
      content: [sampleApp],
      page: 0,
      size: 10,
      totalElements: 1,
      totalPages: 1,
      first: true,
      last: true,
    };

    await TestBed.configureTestingModule({
      imports: [MyApplicationsPageComponent],
      providers: [
        provideRouter([]),
        { provide: MatSnackBar, useValue: { open: vi.fn() } },
        { provide: MatDialog, useValue: { open: dialogOpenSpy } },
        {
          provide: LoanApplicationService,
          useValue: {
            list: () => of(paged),
            submit: () => of(sampleApp),
            cancel: cancelSpy,
            getHistory: () => of([]),
          },
        },
      ],
    }).compileComponents();

    const fixture = TestBed.createComponent(MyApplicationsPageComponent);
    fixture.detectChanges();
    await fixture.whenStable();

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('APP-0001');
    expect(text).toContain('Personal Loan Standard');
    expect(text).toContain('SUBMITTED');

    const comp = fixture.componentInstance;
    comp.cancelApplication(sampleApp);
    expect(dialogOpenSpy).toHaveBeenCalled();
    expect(cancelSpy).toHaveBeenCalledWith(55);
  });
});
