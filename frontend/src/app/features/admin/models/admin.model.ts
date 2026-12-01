export interface OutboxEvent {
  id: number;
  eventType: string;
  aggregateId: string;
  payload: string;
  status: 'PENDING' | 'DONE' | 'FAILED';
  retryCount: number;
  createdAt: string;
  processedAt: string | null;
}

export interface ActuatorHealthComponent {
  status: string;
  details?: Record<string, unknown>;
}

export interface ActuatorHealthResponse {
  status: string;
  components?: Record<string, ActuatorHealthComponent>;
}

export interface ActuatorMetricsIndex {
  names: string[];
}

export interface ActuatorMeasurement {
  statistic: string;
  value: number;
}

export interface ActuatorMetricDetail {
  name: string;
  description?: string;
  baseUnit?: string;
  measurements: ActuatorMeasurement[];
}

export type UserStatus = 'ACTIVE' | 'LOCKED' | 'DISABLED';
export type AdminUserScope = 'STAFF' | 'CUSTOMER' | 'ALL';

export interface AdminUser {
  id: number;
  fullName: string;
  email: string;
  status: UserStatus;
  roles: string[];
  failedLoginAttempts: number;
  lockedUntil: string | null;
  createdAt: string;
}

export interface AdminUserPage {
  content: AdminUser[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  first: boolean;
  last: boolean;
  activeCount?: number;
  lockedCount?: number;
  disabledCount?: number;
}

export interface AdminUsersQuery {
  q?: string;
  role?: string;
  scope?: AdminUserScope;
  page?: number;
  size?: number;
}

export interface CreateStaffUserRequest {
  fullName: string;
  email: string;
  temporaryPassword: string;
  roles: string[];
}

export interface AdminAuditLogEntry {
  id: number;
  actorUserId: number | null;
  entityType: string;
  entityId: number;
  action: string;
  oldValue: unknown;
  newValue: unknown;
  createdAt: string;
}

export interface AdminAuditLogsQuery {
  entityType?: string;
  action?: string;
  actorUserId?: number | null;
  page?: number;
  size?: number;
}
