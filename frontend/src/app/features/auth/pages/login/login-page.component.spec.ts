import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { AuthResponse } from '../../../../core/auth/auth.models';
import { AuthService } from '../../../../core/auth/auth.service';
import { LoginPageComponent } from './login-page.component';

describe('LoginPageComponent', () => {
  const loginSpy = vi.fn();
  const homeRouteForRolesSpy = vi.fn((roles: readonly string[]) =>
    roles.includes('LOAN_OFFICER') ? '/home/officer' : '/home/customer'
  );

  beforeEach(async () => {
    loginSpy.mockReset();
    await TestBed.configureTestingModule({
      imports: [LoginPageComponent],
      providers: [
        provideRouter([]),
        {
          provide: AuthService,
          useValue: {
            login: loginSpy,
            homeRouteForRoles: homeRouteForRolesSpy,
          },
        },
      ],
    }).compileComponents();
  });

  it('does not submit when form is invalid', () => {
    const fixture = TestBed.createComponent(LoginPageComponent);
    const component = fixture.componentInstance;

    component.submit();

    expect(loginSpy).not.toHaveBeenCalled();
  });

  it('redirects to the home page for the user role after login', async () => {
    const fixture = TestBed.createComponent(LoginPageComponent);
    const component = fixture.componentInstance;
    const router = TestBed.inject(Router);
    const navigateSpy = vi.spyOn(router, 'navigateByUrl').mockResolvedValue(true);

    const payload: AuthResponse = {
      tokenType: 'Bearer',
      accessToken: 'access-1',
      accessTokenExpiresAt: '2026-11-29T12:15:00Z',
      refreshToken: 'refresh-1',
      refreshTokenExpiresAt: '2026-12-06T12:00:00Z',
      user: {
        id: 201,
        email: 'officer@truedue.test',
        fullName: 'Priya Nair',
        status: 'ACTIVE',
        roles: ['LOAN_OFFICER'],
        createdAt: '2026-11-29T12:00:00Z',
      },
    };
    loginSpy.mockReturnValue(of(payload));

    component['form'].setValue({ email: 'officer@truedue.test', password: 'Password123!' });
    component.submit();

    expect(loginSpy).toHaveBeenCalledWith({ email: 'officer@truedue.test', password: 'Password123!' });
    expect(navigateSpy).toHaveBeenCalledWith('/home/officer');
  });

  it('shows inline error message when login fails', async () => {
    const fixture = TestBed.createComponent(LoginPageComponent);
    const component = fixture.componentInstance;
    loginSpy.mockReturnValue(
      throwError(() => new HttpErrorResponse({ status: 401, error: { message: 'Invalid credentials' } }))
    );

    component['form'].setValue({ email: 'officer@truedue.test', password: 'WrongPassword1!' });
    component.submit();
    fixture.detectChanges();

    const compiled = fixture.nativeElement as HTMLElement;
    expect(compiled.querySelector('.login-error')?.textContent).toContain('Invalid credentials');
  });
});
