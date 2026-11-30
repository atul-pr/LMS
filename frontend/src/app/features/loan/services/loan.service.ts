import { HttpClient, HttpHeaders, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../../environments/environment';
import { KeysetPageResponse } from '../../../shared/models/keyset-page-response.model';
import {
  CreateRepaymentRequest,
  EmiScheduleItem,
  ForeclosureQuote,
  LoanAccount,
  LoanAccountStatus,
  RepaymentResponse,
} from '../models/loan-account.model';

/**
 * Communicates with loan disbursement, servicing account, EMI schedule, and repayment endpoints.
 */
@Injectable({ providedIn: 'root' })
export class LoanService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = environment.apiUrl;

  listAccountsCursor(params?: {
    status?: LoanAccountStatus | null;
    cursor?: string | null;
    size?: number;
  }): Observable<KeysetPageResponse<LoanAccount>> {
    let httpParams = new HttpParams().set('size', String(params?.size ?? 20));
    if (params?.status) {
      httpParams = httpParams.set('status', params.status);
    }
    if (params?.cursor) {
      httpParams = httpParams.set('cursor', params.cursor);
    }
    return this.http.get<KeysetPageResponse<LoanAccount>>(
      `${this.baseUrl}/api/loan-accounts/cursor`,
      { params: httpParams }
    );
  }

  disburse(applicationId: number): Observable<LoanAccount> {
    return this.http.post<LoanAccount>(
      `${this.baseUrl}/api/applications/${applicationId}/disburse`,
      {}
    );
  }

  getAccount(accountId: number): Observable<LoanAccount> {
    return this.http.get<LoanAccount>(`${this.baseUrl}/api/loan-accounts/${accountId}`);
  }

  getSchedule(accountId: number): Observable<EmiScheduleItem[]> {
    return this.http.get<EmiScheduleItem[]>(
      `${this.baseUrl}/api/loan-accounts/${accountId}/schedule`
    );
  }

  getForeclosureQuote(accountId: number): Observable<ForeclosureQuote> {
    return this.http.get<ForeclosureQuote>(
      `${this.baseUrl}/api/loan-accounts/${accountId}/foreclosure-quote`
    );
  }

  writeOffAccount(accountId: number, reason: string): Observable<LoanAccount> {
    return this.http.post<LoanAccount>(
      `${this.baseUrl}/api/loan-accounts/${accountId}/write-off`,
      { reason }
    );
  }

  listRepayments(accountId: number): Observable<RepaymentResponse[]> {
    return this.http.get<RepaymentResponse[]>(
      `${this.baseUrl}/api/loan-accounts/${accountId}/repayments`
    );
  }

  downloadStatement(accountId: number): Observable<Blob> {
    return this.http.get(`${this.baseUrl}/api/loan-accounts/${accountId}/statement`, {
      responseType: 'blob',
    });
  }

  downloadRepaymentReceipt(accountId: number, repaymentId: number): Observable<Blob> {
    return this.http.get(
      `${this.baseUrl}/api/loan-accounts/${accountId}/repayments/${repaymentId}/receipt`,
      { responseType: 'blob' }
    );
  }

  postRepayment(
    accountId: number,
    payload: CreateRepaymentRequest,
    idempotencyKey: string
  ): Observable<RepaymentResponse> {
    const headers = new HttpHeaders({ 'Idempotency-Key': idempotencyKey });
    return this.http.post<RepaymentResponse>(
      `${this.baseUrl}/api/loan-accounts/${accountId}/repayments`,
      payload,
      { headers }
    );
  }

  createIdempotencyKey(): string {
    if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
      return `rep-${crypto.randomUUID()}`;
    }
    return `rep-${Date.now()}-${Math.random().toString(16).slice(2, 10)}`;
  }
}
