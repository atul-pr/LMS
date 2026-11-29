export interface AuditLogEntry {
  id: number;
  actorUserId: number | null;
  entityType: string;
  entityId: number;
  action: string;
  oldValue: unknown;
  newValue: unknown;
  createdAt: string;
}
