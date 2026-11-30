import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MatSnackBar } from '@angular/material/snack-bar';
import { Router, provideRouter } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { environment } from '../../../environments/environment';
import { authInterceptor } from '../interceptors/auth.interceptor';
import { errorInterceptor } from '../interceptors/error.interceptor';
import { AuthResponse, UserProfile } from './auth.models';
import { AuthService } from './auth.service';
import { TokenStorageService } from './token-storage.service';

describe('AuthService and Interceptors', () => {
  let authService: AuthService;
  let tokenStorage: TokenStorageService;
  let http: HttpClient;
  let httpMock: HttpTestingController;
  let router: Router;
  let snackBarSpy: { open: ReturnType<typeof vi.fn> };

  const demoUser: UserProfile = {
    id: 101,
    email: 'customer@truedue.test',
    fullName: 'Aarav Sharma',
    status: 'ACTIVE',
    roles: ['CUSTOMER'],
    createdAt: '2026-11-29T12:00:00Z',
  };

  const authPayload: AuthResponse = {
    tokenType: 'Bearer',
    accessToken: 'access-1',
    accessTokenExpiresAt: '2026-11-29T12:15:00Z',
    refreshToken: 'refresh-1',
    refreshTokenExpiresAt: '2026-12-06T12:00:00Z',
    user: demoUser,
  };

  beforeEach(() => {
    snackBarSpy = { open: vi.fn() };
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([errorInterceptor, authInterceptor])),
        provideHttpClientTesting(),
        { provide: MatSnackBar, useValue: snackBarSpy },
      ],
    });

    authService = TestBed.inject(AuthService);
    tokenStorage = TestBed.inject(TokenStorageService);
    http = TestBed.inject(HttpClient);
    httpMock = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
    tokenStorage.clear();
  });

  afterEach(() => {
    httpMock.verify();
    tokenStorage.clear();
  });

  it('stores tokens and updates currentUser signal on login', () => {
    authService.login({ email: 'customer@truedue.test', password: 'secret' }).subscribe();

    const req = httpMock.expectOne(`${environment.apiUrl}/api/auth/login`);
    expect(req.request.method).toBe('POST');
    expect(req.request.headers.has('Authorization')).toBe(false);
    req.flush(authPayload);

    expect(tokenStorage.getAccessToken()).toBe('access-1');
    expect(tokenStorage.getRefreshToken()).toBe('refresh-1');
    expect(authService.currentUser()?.email).toBe('customer@truedue.test');
    expect(authService.isAuthenticated()).toBe(true);
  });

  it('refreshes once and retries on 401 without showing an error snackbar', () => {
    tokenStorage.saveTokens('expired-access', 'refresh-1');
    let result: unknown;

    http.get(`${environment.apiUrl}/api/customers/me`).subscribe((res) => {
      result = res;
    });

    const first = httpMock.expectOne(`${environment.apiUrl}/api/customers/me`);
    expect(first.request.headers.get('Authorization')).toBe('Bearer expired-access');
    first.flush({ message: 'Expired' }, { status: 401, statusText: 'Unauthorized' });

    const refreshReq = httpMock.expectOne(`${environment.apiUrl}/api/auth/refresh`);
    refreshReq.flush({ ...authPayload, accessToken: 'fresh-access', refreshToken: 'refresh-2' });

    const retryReq = httpMock.expectOne(`${environment.apiUrl}/api/customers/me`);
    expect(retryReq.request.headers.get('Authorization')).toBe('Bearer fresh-access');
    retryReq.flush({ id: 11 });

    expect(result).toEqual({ id: 11 });
    expect(snackBarSpy.open).not.toHaveBeenCalled();
  });

  it('redirects to login and shows snackbar when refresh fails on 401', () => {
    tokenStorage.saveTokens('expired-access', 'bad-refresh');
    const navigateSpy = vi.spyOn(router, 'navigate').mockResolvedValue(true);
    let capturedError: unknown;

    http.get(`${environment.apiUrl}/api/customers/me`).subscribe({
      error: (err) => {
        capturedError = err;
      },
    });

    const first = httpMock.expectOne(`${environment.apiUrl}/api/customers/me`);
    first.flush({ message: 'Expired' }, { status: 401, statusText: 'Unauthorized' });

    const refreshReq = httpMock.expectOne(`${environment.apiUrl}/api/auth/refresh`);
    refreshReq.flush({ message: 'Refresh token invalid' }, { status: 401, statusText: 'Unauthorized' });

    expect(capturedError).toBeTruthy();
    expect(tokenStorage.getAccessToken()).toBeNull();
    expect(authService.currentUser()).toBeNull();
    expect(navigateSpy).toHaveBeenCalledWith(['/auth/login']);
    expect(snackBarSpy.open).toHaveBeenCalledWith('Refresh token invalid', 'Dismiss', expect.any(Object));
  });

  it('coalesces concurrent refresh calls and errors immediately if no refresh token exists', async () => {
    await expect(firstValueFrom(authService.refresh())).rejects.toThrow('No refresh token available');

    tokenStorage.saveTokens('expired-access', 'refresh-1');
    const results: AuthResponse[] = [];
    authService.refresh().subscribe((r) => results.push(r));
    authService.refresh().subscribe((r) => results.push(r));

    const refreshReq = httpMock.expectOne(`${environment.apiUrl}/api/auth/refresh`);
    expect(refreshReq.request.body).toEqual({ refreshToken: 'refresh-1' });
    refreshReq.flush({ ...authPayload, accessToken: 'coalesced-access', refreshToken: 'refresh-2' });

    expect(results).toHaveLength(2);
    expect(tokenStorage.getAccessToken()).toBe('coalesced-access');
    expect(tokenStorage.getRefreshToken()).toBe('refresh-2');
  });

  it('revokes refresh token on logout and clears session even when backend logout fails', () => {
    const navigateSpy = vi.spyOn(router, 'navigate').mockResolvedValue(true);
    tokenStorage.saveTokens('access-1', 'refresh-1');

    authService.logout().subscribe();
    const logoutReq = httpMock.expectOne(`${environment.apiUrl}/api/auth/logout`);
    expect(logoutReq.request.body).toEqual({ refreshToken: 'refresh-1' });
    logoutReq.flush(null, { status: 500, statusText: 'Server Error' });

    expect(tokenStorage.getAccessToken()).toBeNull();
    expect(tokenStorage.getRefreshToken()).toBeNull();
    expect(authService.isAuthenticated()).toBe(false);
    expect(navigateSpy).toHaveBeenCalledWith(['/auth/login']);

    navigateSpy.mockClear();
    authService.logout().subscribe();
    httpMock.expectNone(`${environment.apiUrl}/api/auth/logout`);
    expect(navigateSpy).toHaveBeenCalledWith(['/auth/login']);
  });

  it('hydrates or clears session in loadCurrentUser and resolves role helpers accurately', async () => {
    expect(await firstValueFrom(authService.loadCurrentUser())).toBeNull();

    tokenStorage.saveTokens('valid-access', 'refresh-1');
    const userPromise = firstValueFrom(authService.loadCurrentUser());
    httpMock.expectOne(`${environment.apiUrl}/api/auth/me`).flush(demoUser);
    expect(await userPromise).toEqual(demoUser);
    expect(authService.hasAnyRole(['CUSTOMER', 'ADMIN'])).toBe(true);
    expect(authService.hasAnyRole(['ADMIN'])).toBe(false);
    expect(authService.homeRouteForCurrentUser()).toBe('/home/customer');

    expect(authService.homeRouteForRoles(['ADMIN', 'CUSTOMER'])).toBe('/home/admin');
    expect(authService.homeRouteForRoles(['APPROVER'])).toBe('/home/approver');
    expect(authService.homeRouteForRoles(['LOAN_OFFICER'])).toBe('/home/officer');
    expect(authService.homeRouteForRoles([])).toBe('/auth/login');

    const failPromise = firstValueFrom(authService.loadCurrentUser());
    httpMock
      .expectOne(`${environment.apiUrl}/api/auth/me`)
      .flush({ message: 'Forbidden' }, { status: 403, statusText: 'Forbidden' });
    expect(await failPromise).toBeNull();
    expect(tokenStorage.getAccessToken()).toBeNull();
    expect(authService.currentUser()).toBeNull();
  });
});
