import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatSnackBar } from '@angular/material/snack-bar';
import { of } from 'rxjs';
import { AuthService } from '../../../../core/auth/auth.service';
import { LoanProduct } from '../../../origination/models/loan-product.model';
import { LoanProductService } from '../../../origination/services/loan-product.service';
import { AdminUser, OutboxEvent } from '../../models/admin.model';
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

  it('loads RBAC users, filters directory, updates roles, and toggles account status', async () => {
    const adminUser: AdminUser = {
      id: 1,
      fullName: 'System Admin',
      email: 'admin@truedue.com',
      status: 'ACTIVE',
      roles: ['ADMIN'],
      failedLoginAttempts: 0,
      lockedUntil: null,
      createdAt: '2026-12-01T00:00:00Z',
    };
    const lockedCustomer: AdminUser = {
      id: 22,
      fullName: 'Aarav Sharma',
      email: 'aarav@truedue.com',
      status: 'LOCKED',
      roles: ['CUSTOMER'],
      failedLoginAttempts: 5,
      lockedUntil: '2026-12-01T12:00:00Z',
      createdAt: '2026-12-01T00:00:00Z',
    };

    const listUsersSpy = vi.fn(() =>
      of({
        content: [adminUser, lockedCustomer],
        page: 0,
        size: 20,
        totalElements: 2,
        totalPages: 1,
        first: true,
        last: true,
      })
    );
    const updateUserRolesSpy = vi.fn(() =>
      of({
        ...lockedCustomer,
        roles: ['CUSTOMER', 'LOAN_OFFICER'],
      })
    );
    const updateUserStatusSpy = vi.fn(() =>
      of({
        ...lockedCustomer,
        status: 'ACTIVE' as const,
        failedLoginAttempts: 0,
        lockedUntil: null,
      })
    );
    const snackSpy = vi.fn();

    await TestBed.configureTestingModule({
      imports: [AdminConsolePageComponent],
      providers: [
        { provide: MatSnackBar, useValue: { open: snackSpy } },
        {
          provide: AuthService,
          useValue: {
            currentUser: signal({
              id: 1,
              email: 'admin@truedue.com',
              fullName: 'System Admin',
              status: 'ACTIVE',
              roles: ['ADMIN'],
              createdAt: '2026-12-01T00:00:00Z',
            }),
          },
        },
        {
          provide: LoanProductService,
          useValue: {
            listAllProducts: () => of([]),
            createProduct: vi.fn(),
            updateProductRates: vi.fn(),
          },
        },
        {
          provide: AdminService,
          useValue: {
            listFailedOutbox: () => of([]),
            retryOutboxEvent: vi.fn(),
            getHealth: () => of({ status: 'UP' }),
            listMetricNames: () => of({ names: [] }),
            getMetric: vi.fn(),
            listUsers: listUsersSpy,
            updateUserRoles: updateUserRolesSpy,
            updateUserStatus: updateUserStatusSpy,
          },
        },
      ],
    }).compileComponents();

    const fixture = TestBed.createComponent(AdminConsolePageComponent);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const comp = fixture.componentInstance;
    expect(comp['users']().length).toBe(2);

    // Filter triggers backend listUsers with search + role parameters
    comp['userFilterForm'].patchValue({ q: 'aarav', role: 'CUSTOMER' });
    comp.applyUserFilters();
    expect(listUsersSpy).toHaveBeenLastCalledWith({
      q: 'aarav',
      role: 'CUSTOMER',
      page: 0,
      size: 20,
    });

    // Guard blocks self-demotion from ADMIN without calling API
    comp.onUserRolesDraftChange(1, ['LOAN_OFFICER']);
    comp.saveUserRoles(adminUser);
    expect(updateUserRolesSpy).not.toHaveBeenCalled();
    expect(snackSpy).toHaveBeenCalledWith(
      'You cannot remove your own ADMIN role.',
      'Dismiss',
      expect.any(Object)
    );

    // Saving another user's roles persists via API and updates local row state
    comp.onUserRolesDraftChange(22, ['CUSTOMER', 'LOAN_OFFICER']);
    comp.saveUserRoles(lockedCustomer);
    expect(updateUserRolesSpy).toHaveBeenCalledWith(22, ['CUSTOMER', 'LOAN_OFFICER']);

    // Unlocking a locked user sets target status ACTIVE
    comp.updateUserStatus(lockedCustomer, 'ACTIVE');
    expect(updateUserStatusSpy).toHaveBeenCalledWith(22, 'ACTIVE');
    const updatedRow = comp['users']().find((u) => u.id === 22);
    expect(updatedRow?.status).toBe('ACTIVE');
    expect(updatedRow?.failedLoginAttempts).toBe(0);
  });
});
