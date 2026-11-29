import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRouteSnapshot, RouterStateSnapshot, UrlTree, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { UserProfile } from '../auth/auth.models';
import { AuthService } from '../auth/auth.service';
import { TokenStorageService } from '../auth/token-storage.service';
import { authGuard } from './auth.guard';
import { roleGuard } from './role.guard';

describe('authGuard and roleGuard', () => {
  const customerUser: UserProfile = {
    id: 101,
    email: 'customer@truedue.test',
    fullName: 'Aarav Sharma',
    status: 'ACTIVE',
    roles: ['CUSTOMER'],
    createdAt: '2026-11-29T12:00:00Z',
  };

  function setup(user: UserProfile | null, token: string | null) {
    const userSig = signal<UserProfile | null>(user);
    const authServiceStub = {
      currentUser: userSig.asReadonly(),
      loadCurrentUser: () => of(user),
      hasAnyRole: (allowed: readonly string[]) => (user ? allowed.some((r) => user.roles.includes(r as never)) : false),
    };
    const tokenStorageStub = {
      getAccessToken: () => token,
    };

    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: AuthService, useValue: authServiceStub },
        { provide: TokenStorageService, useValue: tokenStorageStub },
      ],
    });
  }

  it('redirects unauthenticated user to /auth/login', () => {
    setup(null, null);
    const result = TestBed.runInInjectionContext(() =>
      authGuard({} as ActivatedRouteSnapshot, { url: '/customer' } as RouterStateSnapshot)
    );
    expect(result).toBeInstanceOf(UrlTree);
    expect((result as UrlTree).toString()).toBe('/auth/login?returnUrl=%2Fcustomer');
  });

  it('allows matching role and blocks non-matching role in roleGuard', () => {
    setup(customerUser, 'valid-token');

    const allowedRoute = { data: { roles: ['CUSTOMER', 'ADMIN'] } } as unknown as ActivatedRouteSnapshot;
    const allowedResult = TestBed.runInInjectionContext(() =>
      roleGuard(allowedRoute, {} as RouterStateSnapshot)
    );
    expect(allowedResult).toBe(true);

    const forbiddenRoute = { data: { roles: ['ADMIN'] } } as unknown as ActivatedRouteSnapshot;
    const forbiddenResult = TestBed.runInInjectionContext(() =>
      roleGuard(forbiddenRoute, {} as RouterStateSnapshot)
    );
    expect(forbiddenResult).toBeInstanceOf(UrlTree);
    expect((forbiddenResult as UrlTree).toString()).toBe('/403');
  });
});
