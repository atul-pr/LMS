import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { AuthResponse } from '../../../../core/auth/auth.models';
import { AuthService } from '../../../../core/auth/auth.service';
import { RegisterPageComponent } from './register-page.component';

describe('RegisterPageComponent', () => {
  const registerSpy = vi.fn();

  beforeEach(async () => {
    registerSpy.mockReset();
    await TestBed.configureTestingModule({
      imports: [RegisterPageComponent],
      providers: [provideRouter([]), { provide: AuthService, useValue: { register: registerSpy } }],
    }).compileComponents();
  });

  it('prevents submission when form is invalid and redirects to /customer/profile on success', () => {
    const fixture = TestBed.createComponent(RegisterPageComponent);
    const component = fixture.componentInstance;
    const router = TestBed.inject(Router);
    const navigateSpy = vi.spyOn(router, 'navigateByUrl').mockResolvedValue(true);

    component.submit();
    expect(registerSpy).not.toHaveBeenCalled();

    const response: AuthResponse = {
      tokenType: 'Bearer',
      accessToken: 'jwt-1',
      accessTokenExpiresAt: '2026-12-01T01:00:00Z',
      refreshToken: 'ref-1',
      refreshTokenExpiresAt: '2026-12-08T01:00:00Z',
      user: {
        id: 501,
        email: 'new@truedue.test',
        fullName: 'New Borrower',
        status: 'ACTIVE',
        roles: ['CUSTOMER'],
        createdAt: '2026-12-01T00:00:00Z',
      },
    };
    registerSpy.mockReturnValue(of(response));

    component['form'].setValue({
      fullName: 'New Borrower',
      email: 'new@truedue.test',
      password: 'Password123!',
    });
    component.submit();

    expect(registerSpy).toHaveBeenCalledWith({
      fullName: 'New Borrower',
      email: 'new@truedue.test',
      password: 'Password123!',
    });
    expect(navigateSpy).toHaveBeenCalledWith('/customer/profile');
  });

  it('displays duplicate email conflict errors inline', () => {
    const fixture = TestBed.createComponent(RegisterPageComponent);
    const component = fixture.componentInstance;
    registerSpy.mockReturnValue(
      throwError(
        () =>
          new HttpErrorResponse({
            status: 409,
            error: { message: 'An account with this email is already registered' },
          })
      )
    );

    component['form'].setValue({
      fullName: 'Existing User',
      email: 'existing@truedue.test',
      password: 'Password123!',
    });
    component.submit();
    fixture.detectChanges();

    expect((fixture.nativeElement as HTMLElement).textContent).toContain(
      'An account with this email is already registered'
    );
  });
});
