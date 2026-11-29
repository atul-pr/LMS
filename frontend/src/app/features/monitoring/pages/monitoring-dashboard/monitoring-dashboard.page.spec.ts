import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { PageEvent } from '@angular/material/paginator';
import { provideRouter } from '@angular/router';
import { Subject, of, throwError } from 'rxjs';
import { PagedResponse } from '../../../../shared/models/paged-response.model';
import { BucketMetric, MonitoringSummary, RiskyAccount } from '../../models/monitoring.model';
import { MonitoringService } from '../../services/monitoring.service';
import { MonitoringDashboardPageComponent } from './monitoring-dashboard.page';

describe('MonitoringDashboardPageComponent', () => {
  const sampleSummary: MonitoringSummary = {
    totalAccounts: 4,
    totalOutstanding: 5000,
    overdueAmount: 2700,
    npaCount: 1,
    npaPercentage: 25,
  };

  const sampleBuckets: BucketMetric[] = [
    { classification: 'STANDARD', accountCount: 1, outstandingAmount: 1050 },
    { classification: 'SMA_0', accountCount: 1, outstandingAmount: 900 },
    { classification: 'SMA_1', accountCount: 0, outstandingAmount: 0 },
    { classification: 'SMA_2', accountCount: 1, outstandingAmount: 1350 },
    { classification: 'NPA', accountCount: 1, outstandingAmount: 1700 },
  ];

  const pageZero: PagedResponse<RiskyAccount> = {
    content: [
      {
        riskRank: 1,
        loanAccountId: 4,
        accountNumber: 'LN-M-4',
        customerId: 104,
        dpd: 110,
        classification: 'NPA',
        status: 'DELINQUENT',
        totalOutstanding: 1700,
        overdueAmount: 1700,
        nextDueDate: '2026-08-11',
      },
    ],
    page: 0,
    size: 10,
    totalElements: 3,
    totalPages: 2,
    first: true,
    last: false,
  };

  it('shows loading state then renders summary KPIs, bucket chart legend, and paginated risky accounts', async () => {
    const summary$ = new Subject<MonitoringSummary>();
    const getRiskySpy = vi
      .fn()
      .mockReturnValueOnce(of(pageZero))
      .mockReturnValueOnce(
        of({
          ...pageZero,
          page: 1,
          first: false,
          last: true,
          content: [
            {
              ...pageZero.content[0],
              riskRank: 3,
              loanAccountId: 2,
              accountNumber: 'LN-M-2',
              dpd: 15,
              classification: 'SMA_0',
            },
          ],
        } satisfies PagedResponse<RiskyAccount>)
      );

    await TestBed.configureTestingModule({
      imports: [MonitoringDashboardPageComponent],
      providers: [
        provideRouter([]),
        {
          provide: MonitoringService,
          useValue: {
            getSummary: () => summary$.asObservable(),
            getBuckets: () => of(sampleBuckets),
            getRiskyAccounts: getRiskySpy,
          },
        },
      ],
    }).compileComponents();

    const fixture = TestBed.createComponent(MonitoringDashboardPageComponent);
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('mat-spinner')).not.toBeNull();

    summary$.next(sampleSummary);
    summary$.complete();
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('5,000.00');
    expect(text).toContain('2,700.00');
    expect(text).toContain('25.00%');
    expect(text).toContain('LN-M-4');
    expect(text).toContain('SMA_2');
    expect(fixture.nativeElement.querySelector('canvas')).not.toBeNull();

    fixture.componentInstance.onPageChange({ pageIndex: 1, pageSize: 10, length: 3 } as PageEvent);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(getRiskySpy).toHaveBeenCalledWith(1, 10);
    expect((fixture.nativeElement as HTMLElement).textContent ?? '').toContain('LN-M-2');
  });

  it('displays error message and reloads when retry is clicked', async () => {
    const getSummarySpy = vi
      .fn()
      .mockReturnValueOnce(throwError(() => new HttpErrorResponse({ status: 500 })))
      .mockReturnValueOnce(of(sampleSummary));

    await TestBed.configureTestingModule({
      imports: [MonitoringDashboardPageComponent],
      providers: [
        provideRouter([]),
        {
          provide: MonitoringService,
          useValue: {
            getSummary: getSummarySpy,
            getBuckets: () => of(sampleBuckets),
            getRiskyAccounts: () => of(pageZero),
          },
        },
      ],
    }).compileComponents();

    const fixture = TestBed.createComponent(MonitoringDashboardPageComponent);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    expect((fixture.nativeElement as HTMLElement).textContent ?? '').toContain(
      'Unable to load monitoring metrics'
    );

    const retryButton = Array.from(
      (fixture.nativeElement as HTMLElement).querySelectorAll('button')
    ).find((btn) => btn.textContent?.includes('Retry')) as HTMLButtonElement;
    retryButton.click();
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(getSummarySpy).toHaveBeenCalledTimes(2);
    expect((fixture.nativeElement as HTMLElement).textContent ?? '').toContain('LN-M-4');
  });
});
