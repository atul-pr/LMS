import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../../environments/environment';
import {
  ActuatorHealthResponse,
  ActuatorMetricDetail,
  ActuatorMetricsIndex,
  OutboxEvent,
} from '../models/admin.model';

@Injectable({ providedIn: 'root' })
export class AdminService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = environment.apiUrl;

  listFailedOutbox(limit = 50): Observable<OutboxEvent[]> {
    const params = new HttpParams().set('limit', String(limit));
    return this.http.get<OutboxEvent[]>(`${this.baseUrl}/api/admin/outbox/failed`, { params });
  }

  retryOutboxEvent(id: number): Observable<OutboxEvent> {
    return this.http.post<OutboxEvent>(`${this.baseUrl}/api/admin/outbox/${id}/retry`, {});
  }

  getHealth(): Observable<ActuatorHealthResponse> {
    return this.http.get<ActuatorHealthResponse>(`${this.baseUrl}/actuator/health`);
  }

  listMetricNames(): Observable<ActuatorMetricsIndex> {
    return this.http.get<ActuatorMetricsIndex>(`${this.baseUrl}/actuator/metrics`);
  }

  getMetric(name: string): Observable<ActuatorMetricDetail> {
    return this.http.get<ActuatorMetricDetail>(
      `${this.baseUrl}/actuator/metrics/${encodeURIComponent(name)}`
    );
  }
}
