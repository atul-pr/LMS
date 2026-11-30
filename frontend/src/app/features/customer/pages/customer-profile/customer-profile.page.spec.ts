import { HttpErrorResponse } from '@angular/common/http';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatSnackBar } from '@angular/material/snack-bar';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { UserProfile } from '../../../../core/auth/auth.models';
import { AuthService } from '../../../../core/auth/auth.service';
import { CustomerProfile } from '../../models/customer.model';
import { CustomerService } from '../../services/customer.service';
import { CustomerProfilePageComponent } from './customer-profile.page';

describe('CustomerProfilePageComponent', () => {
  const sampleProfile: CustomerProfile = {
    id: 11,
    userId: 101,
    fullName: 'Aarav Sharma',
    email: 'customer@truedue.test',
    phone: '+91-9876543210',
    nationalIdMasked: 'XXXX-XXXX-4321',
    dateOfBirth: '1994-06-15',
    monthlyIncome: 120000,
    creditScore: 760,
    kycStatus: 'VERIFIED',
    createdAt: '2026-12-01T00:00:00Z',
    updatedAt: '2026-12-01T00:00:00Z',
  };

  const userSig = signal<UserProfile | null>({
    id: 101,
    email: 'customer@truedue.test',
    fullName: 'Aarav Sharma',
    status: 'ACTIVE',
    roles: ['CUSTOMER'],
    createdAt: '2026-12-01T00:00:00Z',
  });

  it('shows KYC onboarding form on 404 and renders saved profile after submit', async () => {
    const createProfileSpy = vi.fn().mockReturnValue(of(sampleProfile));

    await TestBed.configureTestingModule({
      imports: [CustomerProfilePageComponent],
      providers: [
        provideRouter([]),
        { provide: MatSnackBar, useValue: { open: vi.fn() } },
        { provide: AuthService, useValue: { currentUser: userSig.asReadonly() } },
        {
          provide: CustomerService,
          useValue: {
            getOwnProfile: () => throwError(() => new HttpErrorResponse({ status: 404 })),
            createProfile: createProfileSpy,
          },
        },
      ],
    }).compileComponents();

    const fixture = TestBed.createComponent(CustomerProfilePageComponent);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).toContain('Complete KYC Profile');

    const comp = fixture.componentInstance as unknown as {
      form: { patchValue: (v: Record<string, unknown>) => void };
      submit: () => void;
    };
    comp.form.patchValue({
      phone: '+91-9876543210',
      nationalIdMasked: 'XXXX-XXXX-4321',
      dateOfBirth: '1994-06-15',
      monthlyIncome: 120000,
    });
    comp.submit();
    fixture.detectChanges();

    expect(createProfileSpy).toHaveBeenCalledTimes(1);
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('KYC Status: VERIFIED');
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('XXXX-XXXX-4321');
  });
});
