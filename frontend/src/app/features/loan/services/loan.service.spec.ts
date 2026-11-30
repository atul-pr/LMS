import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { environment } from '../../../../environments/environment';
import { LoanService } from './loan.service';

describe('LoanService', () => {
  let service: LoanService;
  let httpMock: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    service = TestBed.inject(LoanService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('calls disburse, account, schedule, and idempotent repayment endpoints', () => {
    service.disburse(55).subscribe();
    const disburseReq = httpMock.expectOne(`${environment.apiUrl}/api/applications/55/disburse`);
    expect(disburseReq.request.method).toBe('POST');
    disburseReq.flush({ id: 77, accountNumber: 'LN-0077' });

    service.getAccount(77).subscribe();
    const accountReq = httpMock.expectOne(`${environment.apiUrl}/api/loan-accounts/77`);
    expect(accountReq.request.method).toBe('GET');
    accountReq.flush({ id: 77, accountNumber: 'LN-0077' });

    service.getSchedule(77).subscribe();
    const scheduleReq = httpMock.expectOne(`${environment.apiUrl}/api/loan-accounts/77/schedule`);
    expect(scheduleReq.request.method).toBe('GET');
    scheduleReq.flush([]);

    service.getForeclosureQuote(77).subscribe();
    const quoteReq = httpMock.expectOne(`${environment.apiUrl}/api/loan-accounts/77/foreclosure-quote`);
    expect(quoteReq.request.method).toBe('GET');
    quoteReq.flush({ loanAccountId: 77, totalPayoffAmount: 40500 });

    service.writeOffAccount(77, 'Delinquent NPA').subscribe();
    const writeOffReq = httpMock.expectOne(`${environment.apiUrl}/api/loan-accounts/77/write-off`);
    expect(writeOffReq.request.method).toBe('POST');
    expect(writeOffReq.request.body).toEqual({ reason: 'Delinquent NPA' });
    writeOffReq.flush({ id: 77, status: 'WRITTEN_OFF' });

    service
      .postRepayment(77, { amount: 250, paymentMethod: 'UPI' }, 'idem-key-123')
      .subscribe();
    const repayReq = httpMock.expectOne(`${environment.apiUrl}/api/loan-accounts/77/repayments`);
    expect(repayReq.request.method).toBe('POST');
    expect(repayReq.request.headers.get('Idempotency-Key')).toBe('idem-key-123');
    expect(repayReq.request.body).toEqual({ amount: 250, paymentMethod: 'UPI' });
    repayReq.flush({ id: 901 });
  });
});
