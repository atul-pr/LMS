import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../../environments/environment';
import { PagedResponse } from '../../../shared/models/paged-response.model';
import { AuditLogEntry } from '../models/audit-log.model';
import {
  CreateLoanApplicationDraftRequest,
  LoanApplication,
  LoanStatus,
  UpdateLoanApplicationDraftRequest,
} from '../models/loan-application.model';

export interface ListLoanApplicationsQuery {
  status?: LoanStatus | null;
  page?: number;
  size?: number;
  sort?: string;
}

@Injectable({ providedIn: 'root' })
export class LoanApplicationService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = `${environment.apiUrl}/api/loan-applications`;
  private readonly historyBaseUrl = `${environment.apiUrl}/api/applications`;

  createDraft(request: CreateLoanApplicationDraftRequest): Observable<LoanApplication> {
    return this.http.post<LoanApplication>(this.baseUrl, request);
  }

  updateDraft(id: number, request: UpdateLoanApplicationDraftRequest): Observable<LoanApplication> {
    return this.http.put<LoanApplication>(`${this.baseUrl}/${id}`, request);
  }

  submit(id: number): Observable<LoanApplication> {
    return this.http.post<LoanApplication>(`${this.baseUrl}/${id}/submit`, {});
  }

  startReview(id: number): Observable<LoanApplication> {
    return this.http.post<LoanApplication>(`${this.baseUrl}/${id}/start-review`, {});
  }

  approve(id: number): Observable<LoanApplication> {
    return this.http.post<LoanApplication>(`${this.baseUrl}/${id}/approve`, {});
  }

  reject(id: number, reason: string): Observable<LoanApplication> {
    return this.http.post<LoanApplication>(`${this.baseUrl}/${id}/reject`, { reason });
  }

  cancel(id: number): Observable<LoanApplication> {
    return this.http.post<LoanApplication>(`${this.baseUrl}/${id}/cancel`, {});
  }

  getById(id: number): Observable<LoanApplication> {
    return this.http.get<LoanApplication>(`${this.baseUrl}/${id}`);
  }

  list(query: ListLoanApplicationsQuery = {}): Observable<PagedResponse<LoanApplication>> {
    let params = new HttpParams();
    if (query.status) {
      params = params.set('status', query.status);
    }
    if (query.page !== undefined) {
      params = params.set('page', String(query.page));
    }
    if (query.size !== undefined) {
      params = params.set('size', String(query.size));
    }
    if (query.sort) {
      params = params.set('sort', query.sort);
    }
    return this.http.get<PagedResponse<LoanApplication>>(this.baseUrl, { params });
  }

  getHistory(id: number): Observable<AuditLogEntry[]> {
    return this.http.get<AuditLogEntry[]>(`${this.historyBaseUrl}/${id}/history`);
  }

  downloadSanctionLetter(id: number): Observable<Blob> {
    return this.http.get(`${this.baseUrl}/${id}/sanction-letter`, { responseType: 'blob' });
  }
}
