import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../../environments/environment';
import { PagedResponse } from '../../../shared/models/paged-response.model';
import {
  ActuatorHealthResponse,
  ActuatorMetricDetail,
  ActuatorMetricsIndex,
  AdminAuditLogEntry,
  AdminAuditLogsQuery,
  AdminUser,
  AdminUserPage,
  AdminUsersQuery,
  CreateStaffUserRequest,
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

  listUsers(query: AdminUsersQuery = {}): Observable<AdminUserPage> {
    let params = new HttpParams()
      .set('page', String(query.page ?? 0))
      .set('size', String(query.size ?? 20));
    if (query.q && query.q.trim().length > 0) {
      params = params.set('q', query.q.trim());
    }
    if (query.role && query.role.trim().length > 0) {
      params = params.set('role', query.role.trim());
    }
    if (query.scope) {
      params = params.set('scope', query.scope);
    }
    return this.http.get<AdminUserPage>(`${this.baseUrl}/api/admin/users`, { params });
  }

  createStaffUser(payload: CreateStaffUserRequest): Observable<AdminUser> {
    return this.http.post<AdminUser>(`${this.baseUrl}/api/admin/users`, payload);
  }

  listAuditLogs(query: AdminAuditLogsQuery = {}): Observable<PagedResponse<AdminAuditLogEntry>> {
    let params = new HttpParams()
      .set('page', String(query.page ?? 0))
      .set('size', String(query.size ?? 20));
    if (query.entityType && query.entityType.trim().length > 0) {
      params = params.set('entityType', query.entityType.trim());
    }
    if (query.action && query.action.trim().length > 0) {
      params = params.set('action', query.action.trim());
    }
    if (query.actorUserId !== undefined && query.actorUserId !== null) {
      params = params.set('actorUserId', String(query.actorUserId));
    }
    return this.http.get<PagedResponse<AdminAuditLogEntry>>(
      `${this.baseUrl}/api/admin/audit-logs`,
      { params }
    );
  }

  updateUserRoles(userId: number, roles: string[]): Observable<AdminUser> {
    return this.http.put<AdminUser>(`${this.baseUrl}/api/admin/users/${userId}/roles`, { roles });
  }

  updateUserStatus(userId: number, status: 'ACTIVE' | 'DISABLED'): Observable<AdminUser> {
    return this.http.patch<AdminUser>(`${this.baseUrl}/api/admin/users/${userId}/status`, {
      status,
    });
  }
}
