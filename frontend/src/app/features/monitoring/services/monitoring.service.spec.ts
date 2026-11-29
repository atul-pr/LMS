import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { environment } from '../../../../environments/environment';
import { MonitoringService } from './monitoring.service';

describe('MonitoringService', () => {
  let service: MonitoringService;
  let httpMock: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    service = TestBed.inject(MonitoringService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('requests summary, buckets, and paginated risky accounts endpoints', () => {
    service.getSummary().subscribe();
    const summaryReq = httpMock.expectOne(`${environment.apiUrl}/api/monitoring/summary`);
    expect(summaryReq.request.method).toBe('GET');
    summaryReq.flush({
      totalAccounts: 4,
      totalOutstanding: 5000,
      overdueAmount: 2700,
      npaCount: 1,
      npaPercentage: 25,
    });

    service.getBuckets().subscribe();
    const bucketsReq = httpMock.expectOne(`${environment.apiUrl}/api/monitoring/buckets`);
    expect(bucketsReq.request.method).toBe('GET');
    bucketsReq.flush([]);

    service.getRiskyAccounts(1, 5, 1).subscribe();
    const riskyReq = httpMock.expectOne(
      `${environment.apiUrl}/api/monitoring/risky-accounts?page=1&size=5&minDpd=1`
    );
    expect(riskyReq.request.method).toBe('GET');
    riskyReq.flush({
      content: [],
      page: 1,
      size: 5,
      totalElements: 0,
      totalPages: 0,
      first: false,
      last: true,
    });
  });
});
