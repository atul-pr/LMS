import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../../environments/environment';
import { PagedResponse } from '../../../shared/models/paged-response.model';
import {
  LedgerEntriesQuery,
  LedgerEntry,
  TrialBalanceResponse,
} from '../models/ledger.model';

/**
 * Fetches Trial Balance summaries and filtered double-entry General Ledger postings.
 */
@Injectable({ providedIn: 'root' })
export class LedgerService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = `${environment.apiUrl}/api/ledger`;

  getTrialBalance(from?: string | null, to?: string | null): Observable<TrialBalanceResponse> {
    let params = new HttpParams();
    if (from) {
      params = params.set('from', from);
    }
    if (to) {
      params = params.set('to', to);
    }
    return this.http.get<TrialBalanceResponse>(`${this.baseUrl}/trial-balance`, { params });
  }

  listEntries(query: LedgerEntriesQuery = {}): Observable<PagedResponse<LedgerEntry>> {
    let params = new HttpParams()
      .set('page', String(query.page ?? 0))
      .set('size', String(query.size ?? 25));

    if (query.from) {
      params = params.set('from', query.from);
    }
    if (query.to) {
      params = params.set('to', query.to);
    }
    if (query.accountCode) {
      params = params.set('accountCode', query.accountCode);
    }
    if (query.loanAccountId !== undefined && query.loanAccountId !== null) {
      params = params.set('loanAccountId', String(query.loanAccountId));
    }
    if (query.transactionRef) {
      params = params.set('transactionRef', query.transactionRef);
    }

    return this.http.get<PagedResponse<LedgerEntry>>(`${this.baseUrl}/entries`, { params });
  }
}
