import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRouteSnapshot, RouterStateSnapshot, UrlTree, provideRouter } from '@angular/router';
import { Observable, firstValueFrom, of } from 'rxjs';
import { UserProfile } from '../auth/auth.models';
import { AuthService } from '../auth/auth.service';
import { TokenStorageService } from '../auth/token-storage.service';
import { authGuard } from './auth.guard';
import { roleHomeRedirectGuard } from './role-home-redirect.guard';
import { roleGuard } from './role.guard';

describe('Auth and Role Guards', () => {
  const customerUser: UserProfile = {
    id: 101,
    email: 'customer@truedue.test',
    fullName: 'Aarav Sharma',
    status: 'ACTIVE',
    roles: ['CUSTOMER'],
    createdAt: '2026-11-29T12:00:00Z',
  };

  const officerUser: UserProfile = {
    ...customerUser,
    id: 201,
    email: 'officer@truedue.test',
    roles: ['LOAN_OFFICER'],
  };

  function setup(user: UserProfile | null, token: string | null, hydratedUser: UserProfile | null = user) {
    const userSig = signal<UserProfile | null>(user);
    const loadCurrentUserSpy = vi.fn(() => {
      userSig.set(hydratedUser);
      return of(hydratedUser);
    });

    const authServiceStub = {
      currentUser: userSig.asReadonly(),
      loadCurrentUser: loadCurrentUserSpy,
      hasAnyRole: (allowed: readonly string[]) => {
        const current = userSig();
        return current ? allowed.some((r) => current.roles.includes(r as never)) : false;
      },
      homeRouteForCurrentUser: () => {
        const current = userSig();
        return current?.roles.includes('LOAN_OFFICER') ? '/home/officer' : '/home/customer';
      },
      homeRouteForRoles: (roles: readonly string[]) =>
        roles.includes('LOAN_OFFICER') ? '/home/officer' : '/home/customer',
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

    return { loadCurrentUserSpy };
  }

  it('redirects unauthenticated users, skips returnUrl on root, and allows hydrated sessions in authGuard', async () => {
    setup(null, null);
    const protectedRedirect = TestBed.runInInjectionContext(() =>
      authGuard({} as ActivatedRouteSnapshot, { url: '/customer' } as RouterStateSnapshot)
    );
    expect(protectedRedirect).toBeInstanceOf(UrlTree);
    expect((protectedRedirect as UrlTree).toString()).toBe('/auth/login?returnUrl=%2Fcustomer');

    const rootRedirect = TestBed.runInInjectionContext(() =>
      authGuard({} as ActivatedRouteSnapshot, { url: '/' } as RouterStateSnapshot)
    );
    expect((rootRedirect as UrlTree).toString()).toBe('/auth/login');

    TestBed.resetTestingModule();
    setup(customerUser, 'valid-token');
    expect(
      TestBed.runInInjectionContext(() =>
        authGuard({} as ActivatedRouteSnapshot, { url: '/home/customer' } as RouterStateSnapshot)
      )
    ).toBe(true);

    TestBed.resetTestingModule();
    const { loadCurrentUserSpy } = setup(null, 'valid-token', customerUser);
    const hydratedResult$ = TestBed.runInInjectionContext(() =>
      authGuard({} as ActivatedRouteSnapshot, { url: '/home/customer' } as RouterStateSnapshot)
    ) as Observable<boolean | UrlTree>;
    expect(await firstValueFrom(hydratedResult$)).toBe(true);
    expect(loadCurrentUserSpy).toHaveBeenCalledTimes(1);
  });

  it('enforces roles for cached and hydrated sessions in roleGuard', async () => {
    setup(customerUser, 'valid-token');

    const unrestricted = TestBed.runInInjectionContext(() =>
      roleGuard({ data: {} } as unknown as ActivatedRouteSnapshot, {} as RouterStateSnapshot)
    );
    expect(unrestricted).toBe(true);

    const allowedRoute = { data: { roles: ['CUSTOMER', 'ADMIN'] } } as unknown as ActivatedRouteSnapshot;
    expect(
      TestBed.runInInjectionContext(() => roleGuard(allowedRoute, {} as RouterStateSnapshot))
    ).toBe(true);

    const forbiddenRoute = { data: { roles: ['ADMIN'] } } as unknown as ActivatedRouteSnapshot;
    const forbiddenResult = TestBed.runInInjectionContext(() =>
      roleGuard(forbiddenRoute, {} as RouterStateSnapshot)
    );
    expect((forbiddenResult as UrlTree).toString()).toBe('/403');

    TestBed.resetTestingModule();
    setup(null, null, null);
    const unauthResult$ = TestBed.runInInjectionContext(() =>
      roleGuard(allowedRoute, {} as RouterStateSnapshot)
    ) as Observable<boolean | UrlTree>;
    expect(((await firstValueFrom(unauthResult$)) as UrlTree).toString()).toBe('/auth/login');
  });

  it('routes to role home or login across cached and token-hydrated states in roleHomeRedirectGuard', async () => {
    setup(null, null);
    const noToken = TestBed.runInInjectionContext(() =>
      roleHomeRedirectGuard({} as ActivatedRouteSnapshot, {} as RouterStateSnapshot)
    ) as UrlTree;
    expect(noToken.toString()).toBe('/auth/login');

    TestBed.resetTestingModule();
    setup(officerUser, 'token');
    const cachedUser = TestBed.runInInjectionContext(() =>
      roleHomeRedirectGuard({} as ActivatedRouteSnapshot, {} as RouterStateSnapshot)
    ) as UrlTree;
    expect(cachedUser.toString()).toBe('/home/officer');

    TestBed.resetTestingModule();
    setup(null, 'token', officerUser);
    const hydratedRedirect$ = TestBed.runInInjectionContext(() =>
      roleHomeRedirectGuard({} as ActivatedRouteSnapshot, {} as RouterStateSnapshot)
    ) as Observable<UrlTree>;
    expect((await firstValueFrom(hydratedRedirect$)).toString()).toBe('/home/officer');
  });
});
