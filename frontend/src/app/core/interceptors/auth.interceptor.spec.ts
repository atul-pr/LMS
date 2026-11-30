import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { throwError } from 'rxjs';
import { environment } from '../../../environments/environment';
import { AuthService } from '../auth/auth.service';
import { TokenStorageService } from '../auth/token-storage.service';
import { authInterceptor } from './auth.interceptor';

describe('authInterceptor', () => {
  let http: HttpClient;
  let httpMock: HttpTestingController;
  let clearSessionSpy: ReturnType<typeof vi.fn>;
  let refreshSpy: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    clearSessionSpy = vi.fn();
    refreshSpy = vi.fn();

    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
        {
          provide: TokenStorageService,
          useValue: { getAccessToken: () => 'access-token-123' },
        },
        {
          provide: AuthService,
          useValue: {
            refresh: refreshSpy,
            clearSessionAndRedirect: clearSessionSpy,
          },
        },
      ],
    });

    http = TestBed.inject(HttpClient);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('attaches Bearer token for backend API requests but skips public auth paths and external URLs', () => {
    http.get(`${environment.apiUrl}/api/loan-applications`).subscribe();
    const apiReq = httpMock.expectOne(`${environment.apiUrl}/api/loan-applications`);
    expect(apiReq.request.headers.get('Authorization')).toBe('Bearer access-token-123');
    apiReq.flush({});

    http.post(`${environment.apiUrl}/api/auth/login`, {}).subscribe();
    const loginReq = httpMock.expectOne(`${environment.apiUrl}/api/auth/login`);
    expect(loginReq.request.headers.has('Authorization')).toBe(false);
    loginReq.flush({});

    http.post(`${environment.apiUrl}/api/auth/register`, {}).subscribe();
    const registerReq = httpMock.expectOne(`${environment.apiUrl}/api/auth/register`);
    expect(registerReq.request.headers.has('Authorization')).toBe(false);
    registerReq.flush({});

    http.get('/actuator/metrics').subscribe();
    const actuatorReq = httpMock.expectOne('/actuator/metrics');
    expect(actuatorReq.request.headers.get('Authorization')).toBe('Bearer access-token-123');
    actuatorReq.flush({ names: [] });

    http.get('https://example.com/public.json').subscribe();
    const extReq = httpMock.expectOne('https://example.com/public.json');
    expect(extReq.request.headers.has('Authorization')).toBe(false);
    extReq.flush({});
  });

  it('does not attempt token refresh on 401 for public auth endpoints', () => {
    let status = 0;
    http.post(`${environment.apiUrl}/api/auth/login`, {}).subscribe({
      error: (err) => {
        status = err.status;
      },
    });

    httpMock
      .expectOne(`${environment.apiUrl}/api/auth/login`)
      .flush({ message: 'Bad credentials' }, { status: 401, statusText: 'Unauthorized' });

    expect(status).toBe(401);
    expect(refreshSpy).not.toHaveBeenCalled();
    expect(clearSessionSpy).not.toHaveBeenCalled();
  });

  it('clears session if refresh returns an error', () => {
    refreshSpy.mockReturnValue(throwError(() => new Error('Refresh failed')));
    let caught = false;

    http.get('/api/loan-accounts/1').subscribe({
      error: () => {
        caught = true;
      },
    });

    httpMock
      .expectOne('/api/loan-accounts/1')
      .flush({ message: 'Expired' }, { status: 401, statusText: 'Unauthorized' });

    expect(caught).toBe(true);
    expect(refreshSpy).toHaveBeenCalledTimes(1);
    expect(clearSessionSpy).toHaveBeenCalledTimes(1);
  });
});
