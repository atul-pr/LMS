import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { UserProfile } from '../../core/auth/auth.models';
import { AuthService } from '../../core/auth/auth.service';
import { MainLayoutComponent } from './main-layout.component';

describe('MainLayoutComponent', () => {
  it('shows sidenav menu items matching the current user roles', async () => {
    const officer: UserProfile = {
      id: 201,
      email: 'officer@truedue.test',
      fullName: 'Priya Nair',
      status: 'ACTIVE',
      roles: ['LOAN_OFFICER'],
      createdAt: '2026-11-29T12:00:00Z',
    };

    await TestBed.configureTestingModule({
      imports: [MainLayoutComponent],
      providers: [
        provideRouter([]),
        {
          provide: AuthService,
          useValue: {
            currentUser: signal<UserProfile | null>(officer).asReadonly(),
            logout: () => of(void 0),
          },
        },
      ],
    }).compileComponents();

    const fixture = TestBed.createComponent(MainLayoutComponent);
    fixture.detectChanges();
    await fixture.whenStable();

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Loan Officer Home');
    expect(text).toContain('Customers Directory');
    expect(text).not.toContain('Admin Home');
    expect(text).not.toContain('Customer Home');
  });
});
