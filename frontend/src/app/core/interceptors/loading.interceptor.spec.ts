import { HttpClient, HttpContext, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { LoadingService, SKIP_GLOBAL_LOADING } from '../services/loading.service';
import { loadingInterceptor } from './loading.interceptor';

describe('loadingInterceptor', () => {
  let http: HttpClient;
  let httpMock: HttpTestingController;
  let loadingService: LoadingService;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([loadingInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpClient);
    httpMock = TestBed.inject(HttpTestingController);
    loadingService = TestBed.inject(LoadingService);
  });

  afterEach(() => {
    loadingService.reset();
    httpMock.verify();
  });

  it('tracks concurrent HTTP requests and resets after completion or error', () => {
    expect(loadingService.isLoading()).toBe(false);

    http.get('/api/first').subscribe();
    http.get('/api/second').subscribe({ error: () => {} });

    expect(loadingService.isLoading()).toBe(true);
    expect(loadingService.activeCount()).toBe(2);

    const first = httpMock.expectOne('/api/first');
    first.flush({ ok: true });
    expect(loadingService.isLoading()).toBe(true);
    expect(loadingService.activeCount()).toBe(1);

    const second = httpMock.expectOne('/api/second');
    second.flush({ message: 'Failed' }, { status: 500, statusText: 'Server Error' });
    expect(loadingService.isLoading()).toBe(false);
    expect(loadingService.activeCount()).toBe(0);
  });

  it('skips tracking when SKIP_GLOBAL_LOADING is enabled', () => {
    const context = new HttpContext().set(SKIP_GLOBAL_LOADING, true);
    http.get('/api/silent', { context }).subscribe();

    expect(loadingService.isLoading()).toBe(false);
    expect(loadingService.activeCount()).toBe(0);

    httpMock.expectOne('/api/silent').flush({ ok: true });
    expect(loadingService.isLoading()).toBe(false);
  });
});
