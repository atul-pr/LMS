import { HttpClient, HttpContext, HttpHeaders, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MatSnackBar } from '@angular/material/snack-bar';
import { environment } from '../../../environments/environment';
import { SKIP_ERROR_TOAST, errorInterceptor } from './error.interceptor';

describe('errorInterceptor', () => {
  let http: HttpClient;
  let httpMock: HttpTestingController;
  let snackBarSpy: { open: ReturnType<typeof vi.fn> };

  beforeEach(() => {
    snackBarSpy = { open: vi.fn() };
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([errorInterceptor])),
        provideHttpClientTesting(),
        { provide: MatSnackBar, useValue: snackBarSpy },
      ],
    });
    http = TestBed.inject(HttpClient);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('shows snackbar with backend message or fallback for 403 and 409 errors', () => {
    http.post(`${environment.apiUrl}/api/loan-applications/55/approve`, {}).subscribe({
      error: () => {},
    });
    const req403 = httpMock.expectOne(`${environment.apiUrl}/api/loan-applications/55/approve`);
    req403.flush(
      { message: 'Approver cannot be the user who reviewed the application' },
      { status: 403, statusText: 'Forbidden' }
    );
    expect(snackBarSpy.open).toHaveBeenCalledWith(
      'Approver cannot be the user who reviewed the application',
      'Dismiss',
      expect.any(Object)
    );

    http.put(`${environment.apiUrl}/api/loan-applications/55`, {}).subscribe({
      error: () => {},
    });
    const req409 = httpMock.expectOne(`${environment.apiUrl}/api/loan-applications/55`);
    req409.flush(null, { status: 409, statusText: 'Conflict' });
    expect(snackBarSpy.open).toHaveBeenCalledWith(
      'Conflict: this record was modified or cannot change state right now.',
      'Dismiss',
      expect.any(Object)
    );

    http.post(`${environment.apiUrl}/api/loan-accounts/77/repayments`, {}).subscribe({
      error: () => {},
    });
    const req422 = httpMock.expectOne(`${environment.apiUrl}/api/loan-accounts/77/repayments`);
    req422.flush(
      { message: 'Idempotency-Key was already used with a different request payload' },
      { status: 422, statusText: 'Unprocessable Entity' }
    );
    expect(snackBarSpy.open).toHaveBeenCalledWith(
      'Idempotency-Key was already used with a different request payload',
      'Dismiss',
      expect.any(Object)
    );
  });

  it('handles validation fieldErrors, 429 Retry-After, 500s, and SKIP_ERROR_TOAST consistently', () => {
    http.post(`${environment.apiUrl}/api/loan-applications`, {}).subscribe({ error: () => {} });
    httpMock
      .expectOne(`${environment.apiUrl}/api/loan-applications`)
      .flush(
        { fieldErrors: { requestedAmount: 'must be greater than 0' } },
        { status: 400, statusText: 'Bad Request' }
      );
    expect(snackBarSpy.open).toHaveBeenCalledWith(
      'must be greater than 0',
      'Dismiss',
      expect.any(Object)
    );

    http.post(`${environment.apiUrl}/api/auth/login`, {}).subscribe({ error: () => {} });
    httpMock.expectOne(`${environment.apiUrl}/api/auth/login`).flush(null, {
      status: 429,
      statusText: 'Too Many Requests',
      headers: new HttpHeaders({ 'Retry-After': '30' }),
    });
    expect(snackBarSpy.open).toHaveBeenCalledWith(
      'Too many requests. Please wait 30 seconds and try again.',
      'Dismiss',
      expect.any(Object)
    );

    http.get(`${environment.apiUrl}/api/monitoring/summary`).subscribe({ error: () => {} });
    httpMock
      .expectOne(`${environment.apiUrl}/api/monitoring/summary`)
      .flush(null, { status: 500, statusText: 'Internal Server Error' });
    expect(snackBarSpy.open).toHaveBeenCalledWith(
      'A server error occurred. Please try again shortly.',
      'Dismiss',
      expect.any(Object)
    );

    snackBarSpy.open.mockClear();
    const silentContext = new HttpContext().set(SKIP_ERROR_TOAST, true);
    http
      .get(`${environment.apiUrl}/api/health`, { context: silentContext })
      .subscribe({ error: () => {} });
    httpMock
      .expectOne(`${environment.apiUrl}/api/health`)
      .flush(null, { status: 503, statusText: 'Service Unavailable' });
    expect(snackBarSpy.open).not.toHaveBeenCalled();
  });
});
