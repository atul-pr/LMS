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
