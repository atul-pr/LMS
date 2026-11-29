import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../../environments/environment';
import { PagedResponse } from '../../../shared/models/paged-response.model';
import { BucketMetric, MonitoringSummary, RiskyAccount } from '../models/monitoring.model';

/**
 * Fetches portfolio monitoring KPIs, classification bucket totals, and paginated risky accounts.
 */
@Injectable({ providedIn: 'root' })
export class MonitoringService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = `${environment.apiUrl}/api/monitoring`;

  getSummary(): Observable<MonitoringSummary> {
    return this.http.get<MonitoringSummary>(`${this.baseUrl}/summary`);
  }

  getBuckets(): Observable<BucketMetric[]> {
    return this.http.get<BucketMetric[]>(`${this.baseUrl}/buckets`);
  }

  getRiskyAccounts(
    page = 0,
    size = 10,
    minDpd = 1
  ): Observable<PagedResponse<RiskyAccount>> {
    const params = new HttpParams()
      .set('page', page)
      .set('size', size)
      .set('minDpd', minDpd);
    return this.http.get<PagedResponse<RiskyAccount>>(`${this.baseUrl}/risky-accounts`, {
      params,
    });
  }
}
