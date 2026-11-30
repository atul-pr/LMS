import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { environment } from '../../../../environments/environment';
import { LedgerService } from './ledger.service';

describe('LedgerService', () => {
  let service: LedgerService;
  let httpMock: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    service = TestBed.inject(LedgerService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('fetches trial balance and date-filtered ledger entries', () => {
    service.getTrialBalance('2026-12-01', '2026-12-31').subscribe();
    const tbReq = httpMock.expectOne(
      (req) =>
        req.url === `${environment.apiUrl}/api/ledger/trial-balance` &&
        req.params.get('from') === '2026-12-01' &&
        req.params.get('to') === '2026-12-31'
    );
    expect(tbReq.request.method).toBe('GET');
    tbReq.flush({
      fromDate: '2026-12-01',
      toDate: '2026-12-31',
      totalDebits: 100000,
      totalCredits: 100000,
      balanced: true,
      variance: 0,
      accounts: [],
    });

    service
      .listEntries({
        from: '2026-12-01',
        to: '2026-12-31',
        accountCode: 'CASH',
        loanAccountId: 77,
        transactionRef: 'DISB-1',
        page: 1,
        size: 10,
      })
      .subscribe();
    const entriesReq = httpMock.expectOne(
      (req) =>
        req.url === `${environment.apiUrl}/api/ledger/entries` &&
        req.params.get('from') === '2026-12-01' &&
        req.params.get('accountCode') === 'CASH' &&
        req.params.get('loanAccountId') === '77' &&
        req.params.get('transactionRef') === 'DISB-1' &&
        req.params.get('page') === '1' &&
        req.params.get('size') === '10'
    );
    expect(entriesReq.request.method).toBe('GET');
    entriesReq.flush({
      content: [],
      page: 1,
      size: 10,
      totalElements: 0,
      totalPages: 0,
      first: false,
      last: true,
    });
  });
});
