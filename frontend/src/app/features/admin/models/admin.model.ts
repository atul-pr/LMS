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
}

export interface AdminUsersQuery {
  q?: string;
  role?: string;
  page?: number;
  size?: number;
}
