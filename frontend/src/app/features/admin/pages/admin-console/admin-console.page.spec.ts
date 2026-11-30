import { TestBed } from '@angular/core/testing';
import { MatSnackBar } from '@angular/material/snack-bar';
import { of } from 'rxjs';
import { LoanProduct } from '../../../origination/models/loan-product.model';
import { LoanProductService } from '../../../origination/services/loan-product.service';
import { OutboxEvent } from '../../models/admin.model';
import { AdminService } from '../../services/admin.service';
import { AdminConsolePageComponent } from './admin-console.page';

describe('AdminConsolePageComponent', () => {
  const sampleProduct: LoanProduct = {
    id: 1,
    code: 'PL-STD',
    name: 'Personal Loan Standard',
    minAmount: 10000,
    maxAmount: 500000,
    interestRate: 12.5,
    processingFeeRate: 1,
    minTenureMonths: 6,
    maxTenureMonths: 60,
    status: 'ACTIVE',
  };

  const sampleOutbox: OutboxEvent = {
    id: 42,
    eventType: 'LOAN_APPROVED',
    aggregateId: '55',
    payload: '{}',
    status: 'FAILED',
    retryCount: 5,
    createdAt: '2026-12-01T00:00:00Z',
    processedAt: '2026-12-01T00:05:00Z',
  };

  it('loads products, outbox dead-letter queue, and actuator health/metrics and handles actions', async () => {
    const createProductSpy = vi.fn().mockReturnValue(
      of({ ...sampleProduct, id: 2, code: 'EDU-01', name: 'Education Loan' })
    );
    const updateRatesSpy = vi.fn().mockReturnValue(
      of({ ...sampleProduct, status: 'INACTIVE' })
    );
    const retryOutboxSpy = vi.fn().mockReturnValue(
      of({ ...sampleOutbox, status: 'PENDING', retryCount: 0, processedAt: null })
    );

    await TestBed.configureTestingModule({
      imports: [AdminConsolePageComponent],
      providers: [
        { provide: MatSnackBar, useValue: { open: vi.fn() } },
        {
          provide: LoanProductService,
          useValue: {
            listAllProducts: () => of([sampleProduct]),
            createProduct: createProductSpy,
            updateProductRates: updateRatesSpy,
          },
        },
        {
          provide: AdminService,
          useValue: {
            listFailedOutbox: () => of([sampleOutbox]),
            retryOutboxEvent: retryOutboxSpy,
            getHealth: () =>
              of({
                status: 'UP',
                components: { database: { status: 'UP', details: { validationQuery: 'SELECT 1' } } },
              }),
            listMetricNames: () => of({ names: ['jvm.memory.used'] }),
            getMetric: () =>
              of({
                name: 'jvm.memory.used',
                baseUnit: 'bytes',
                measurements: [{ statistic: 'VALUE', value: 1024 }],
              }),
          },
        },
      ],
    }).compileComponents();

    const fixture = TestBed.createComponent(AdminConsolePageComponent);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const comp = fixture.componentInstance;
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('PL-STD');
    expect(text).toContain('Outbox Dead-Letter (1)');

    comp.toggleProductStatus(sampleProduct);
    expect(updateRatesSpy).toHaveBeenCalledWith(1, {
      interestRate: 12.5,
      processingFeeRate: 1,
      status: 'INACTIVE',
    });

    comp.retryOutbox(sampleOutbox);
    fixture.detectChanges();
    expect(retryOutboxSpy).toHaveBeenCalledWith(42);
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Outbox Dead-Letter (0)');

    comp['productForm'].patchValue({ code: 'EDU-01', name: 'Education Loan' });
    comp.createProduct();
    expect(createProductSpy).toHaveBeenCalled();
  });
});
