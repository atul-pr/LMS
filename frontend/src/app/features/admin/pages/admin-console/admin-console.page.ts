import { DatePipe, DecimalPipe, JsonPipe, KeyValuePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatChipsModule } from '@angular/material/chips';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTableModule } from '@angular/material/table';
import { MatTabsModule } from '@angular/material/tabs';
import { catchError, finalize, forkJoin, of } from 'rxjs';
import { RoleName } from '../../../../core/auth/auth.models';
import { AuthService } from '../../../../core/auth/auth.service';
import { PagedResponse } from '../../../../shared/models/paged-response.model';
import { LoanProduct, LoanProductStatus } from '../../../origination/models/loan-product.model';
import { LoanProductService } from '../../../origination/services/loan-product.service';
import { CreateStaffDialogComponent } from '../../components/create-staff-dialog/create-staff-dialog.component';
import {
  ActuatorHealthResponse,
  ActuatorMetricDetail,
  AdminAuditLogEntry,
  AdminUser,
  AdminUserPage,
  AdminUserScope,
  CreateStaffUserRequest,
  OutboxEvent,
} from '../../models/admin.model';
import { AdminService } from '../../services/admin.service';

const EMPTY_USERS_PAGE: AdminUserPage = {
  content: [],
  page: 0,
  size: 20,
  totalElements: 0,
  totalPages: 0,
  first: true,
  last: true,
  activeCount: 0,
  lockedCount: 0,
  disabledCount: 0,
};

const EMPTY_AUDIT_PAGE: PagedResponse<AdminAuditLogEntry> = {
  content: [],
  page: 0,
  size: 20,
  totalElements: 0,
  totalPages: 0,
  first: true,
  last: true,
};

@Component({
  selector: 'app-admin-console-page',
  imports: [
    DatePipe,
    DecimalPipe,
    JsonPipe,
    KeyValuePipe,
    ReactiveFormsModule,
    MatTabsModule,
    MatCardModule,
    MatTableModule,
    MatButtonModule,
    MatChipsModule,
    MatFormFieldModule,
    MatInputModule,
    MatPaginatorModule,
    MatSelectModule,
    MatProgressSpinnerModule,
  ],
  templateUrl: './admin-console.page.html',
  styleUrl: './admin-console.page.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AdminConsolePageComponent implements OnInit {
  private readonly fb = inject(FormBuilder);
  private readonly loanProductService = inject(LoanProductService);
  private readonly adminService = inject(AdminService);
  private readonly authService = inject(AuthService, { optional: true });
  private readonly dialog = inject(MatDialog, { optional: true });
  private readonly snackBar = inject(MatSnackBar);

  protected readonly trackByProduct = (_index: number, item: LoanProduct): number => item.id;
  protected readonly trackByOutbox = (_index: number, item: OutboxEvent): number => item.id;
  protected readonly trackByUser = (_index: number, item: AdminUser): number => item.id;
  protected readonly trackByAuditLog = (_index: number, item: AdminAuditLogEntry): number => item.id;

  protected readonly availableRoles: RoleName[] = [
    'CUSTOMER',
    'LOAN_OFFICER',
    'APPROVER',
    'ADMIN',
  ];
  protected readonly scopeOptions: readonly { value: AdminUserScope; label: string }[] = [
    { value: 'STAFF', label: 'Internal Staff' },
    { value: 'CUSTOMER', label: 'Customers Only' },
    { value: 'ALL', label: 'All Accounts' },
  ];
  protected readonly auditEntityTypes = [
    'USER',
    'LOAN_APPLICATION',
    'LOAN_ACCOUNT',
    'LOAN_PRODUCT',
    'REPAYMENT',
    'CUSTOMER',
  ];

  protected readonly productColumns = [
    'code',
    'name',
    'amountRange',
    'tenureRange',
    'interestRate',
    'processingFeeRate',
    'status',
    'actions',
  ];
  protected readonly outboxColumns = [
    'id',
    'eventType',
    'aggregateId',
    'retryCount',
    'processedAt',
    'actions',
  ];
  protected readonly userColumns = [
    'user',
    'status',
    'roles',
    'security',
    'createdAt',
    'actions',
  ];
  protected readonly auditColumns = [
    'createdAt',
    'entity',
    'action',
    'actor',
    'changes',
  ];

  protected readonly products = signal<LoanProduct[]>([]);
  protected readonly failedOutbox = signal<OutboxEvent[]>([]);
  protected readonly health = signal<ActuatorHealthResponse | null>(null);
  protected readonly metricNames = signal<string[]>([]);
  protected readonly selectedMetricName = signal<string | null>(null);
  protected readonly selectedMetricDetail = signal<ActuatorMetricDetail | null>(null);

  protected readonly usersPage = signal<AdminUserPage>(EMPTY_USERS_PAGE);
  protected readonly users = computed(() => this.usersPage().content);
  protected readonly totalUsersCount = computed(() => this.usersPage().totalElements);
  protected readonly activeUsersCount = computed(
    () =>
      this.usersPage().activeCount ??
      this.users().filter((u) => u.status === 'ACTIVE').length
  );
  protected readonly lockedUsersCount = computed(
    () =>
      this.usersPage().lockedCount ??
      this.users().filter((u) => u.status === 'LOCKED' || Boolean(u.lockedUntil)).length
  );
  protected readonly disabledUsersCount = computed(
    () =>
      this.usersPage().disabledCount ??
      this.users().filter((u) => u.status === 'DISABLED').length
  );
  protected readonly roleDrafts = signal<Record<number, string[]>>({});
  protected readonly userPageIndex = signal(0);
  protected readonly userPageSize = signal(20);

  protected readonly auditPage = signal<PagedResponse<AdminAuditLogEntry>>(EMPTY_AUDIT_PAGE);
  protected readonly auditLogs = computed(() => this.auditPage().content);
  protected readonly totalAuditCount = computed(() => this.auditPage().totalElements);
  protected readonly auditPageIndex = signal(0);
  protected readonly auditPageSize = signal(20);

  protected readonly loading = signal(true);
  protected readonly loadingUsers = signal(false);
  protected readonly creatingStaff = signal(false);
  protected readonly loadingAuditLogs = signal(false);
  protected readonly submittingProduct = signal(false);
  protected readonly updatingProductId = signal<number | null>(null);
  protected readonly retryingOutboxId = signal<number | null>(null);
  protected readonly savingRolesUserId = signal<number | null>(null);
  protected readonly updatingUserStatusId = signal<number | null>(null);
  protected readonly loadingMetric = signal(false);

  protected readonly productForm = this.fb.nonNullable.group({
    code: ['', [Validators.required, Validators.maxLength(50), Validators.pattern(/^[A-Za-z0-9_-]{2,50}$/)]],
    name: ['', [Validators.required, Validators.maxLength(150)]],
    minAmount: [10000, [Validators.required, Validators.min(1)]],
    maxAmount: [500000, [Validators.required, Validators.min(1)]],
    interestRate: [12.5, [Validators.required, Validators.min(0)]],
    processingFeeRate: [1.0, [Validators.required, Validators.min(0)]],
    minTenureMonths: [6, [Validators.required, Validators.min(1)]],
    maxTenureMonths: [60, [Validators.required, Validators.min(1)]],
  });

  protected readonly userFilterForm = this.fb.nonNullable.group({
    scope: ['STAFF' as AdminUserScope],
    q: [''],
    role: ['' as RoleName | ''],
  });

  protected readonly auditFilterForm = this.fb.nonNullable.group({
    entityType: [''],
    action: [''],
    actorUserId: [''],
  });

  ngOnInit(): void {
    this.loadConsoleData();
  }

  loadConsoleData(): void {
    this.loading.set(true);
    const filter = this.userFilterForm.getRawValue();
    const users$ = this.adminService.listUsers
      ? this.adminService
          .listUsers({
            q: filter.q,
            role: filter.role,
            scope: filter.scope,
            page: this.userPageIndex(),
            size: this.userPageSize(),
          })
          .pipe(catchError(() => of(EMPTY_USERS_PAGE)))
      : of(EMPTY_USERS_PAGE);

    const auditLogs$ = this.adminService.listAuditLogs
      ? this.adminService
          .listAuditLogs({
            page: this.auditPageIndex(),
            size: this.auditPageSize(),
          })
          .pipe(catchError(() => of(EMPTY_AUDIT_PAGE)))
      : of(EMPTY_AUDIT_PAGE);

    forkJoin({
      products: this.loanProductService.listAllProducts(),
      failedOutbox: this.adminService.listFailedOutbox(50),
      health: this.adminService.getHealth(),
      metrics: this.adminService.listMetricNames(),
      users: users$,
      auditLogs: auditLogs$,
    })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe(({ products, failedOutbox, health, metrics, users, auditLogs }) => {
        this.products.set(products);
        this.failedOutbox.set(failedOutbox);
        this.health.set(health);
        this.metricNames.set(metrics.names);
        this.applyUsersPage(users);
        this.auditPage.set(auditLogs);
        if (metrics.names.length > 0 && !this.selectedMetricName()) {
          const preferred = metrics.names.includes('jvm.memory.used')
            ? 'jvm.memory.used'
            : metrics.names[0];
          this.onMetricChange(preferred);
        }
      });
  }

  createProduct(): void {
    if (this.productForm.invalid || this.submittingProduct()) {
      this.productForm.markAllAsTouched();
      return;
    }

    const raw = this.productForm.getRawValue();
    this.submittingProduct.set(true);
    this.loanProductService
      .createProduct({
        code: raw.code.trim().toUpperCase(),
        name: raw.name.trim(),
        minAmount: Number(raw.minAmount),
        maxAmount: Number(raw.maxAmount),
        interestRate: Number(raw.interestRate),
        processingFeeRate: Number(raw.processingFeeRate),
        minTenureMonths: Number(raw.minTenureMonths),
        maxTenureMonths: Number(raw.maxTenureMonths),
      })
      .pipe(finalize(() => this.submittingProduct.set(false)))
      .subscribe((created) => {
        this.products.update((existing) => [...existing, created]);
        this.productForm.reset({
          code: '',
          name: '',
          minAmount: 10000,
          maxAmount: 500000,
          interestRate: 12.5,
          processingFeeRate: 1.0,
          minTenureMonths: 6,
          maxTenureMonths: 60,
        });
        this.snackBar.open(`Loan product ${created.code} created.`, 'Dismiss', { duration: 4000 });
      });
  }

  toggleProductStatus(product: LoanProduct): void {
    if (this.updatingProductId() === product.id) {
      return;
    }

    const nextStatus: LoanProductStatus = product.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE';
    this.updatingProductId.set(product.id);
    this.loanProductService
      .updateProductRates(product.id, {
        interestRate: product.interestRate,
        processingFeeRate: product.processingFeeRate,
        status: nextStatus,
      })
      .pipe(finalize(() => this.updatingProductId.set(null)))
      .subscribe((updated) => {
        this.products.update((items) =>
          items.map((item) => (item.id === updated.id ? updated : item))
        );
        this.snackBar.open(
          `Product ${updated.code} is now ${updated.status}.`,
          'Dismiss',
          { duration: 3500 }
        );
      });
  }

  retryOutbox(event: OutboxEvent): void {
    if (this.retryingOutboxId() === event.id) {
      return;
    }
    this.retryingOutboxId.set(event.id);
    this.adminService
      .retryOutboxEvent(event.id)
      .pipe(finalize(() => this.retryingOutboxId.set(null)))
      .subscribe(() => {
        this.failedOutbox.update((items) => items.filter((item) => item.id !== event.id));
        this.snackBar.open(`Outbox event #${event.id} requeued.`, 'Dismiss', { duration: 3500 });
      });
  }

  onMetricChange(metricName: string): void {
    this.selectedMetricName.set(metricName);
    this.loadingMetric.set(true);
    this.adminService
      .getMetric(metricName)
      .pipe(finalize(() => this.loadingMetric.set(false)))
      .subscribe((detail) => this.selectedMetricDetail.set(detail));
  }

  loadUsers(): void {
    if (!this.adminService.listUsers) {
      return;
    }
    const filter = this.userFilterForm.getRawValue();
    this.loadingUsers.set(true);
    this.adminService
      .listUsers({
        q: filter.q,
        role: filter.role,
        scope: filter.scope,
        page: this.userPageIndex(),
        size: this.userPageSize(),
      })
      .pipe(finalize(() => this.loadingUsers.set(false)))
      .subscribe((page) => this.applyUsersPage(page));
  }

  applyUserFilters(): void {
    this.userPageIndex.set(0);
    this.loadUsers();
  }

  resetUserFilters(): void {
    this.userFilterForm.reset({ scope: 'STAFF', q: '', role: '' });
    this.userPageIndex.set(0);
    this.loadUsers();
  }

  openCreateStaffDialog(): void {
    if (!this.dialog || this.creatingStaff()) {
      return;
    }
    const ref = this.dialog.open<
      CreateStaffDialogComponent,
      undefined,
      CreateStaffUserRequest
    >(CreateStaffDialogComponent);
    ref.afterClosed().subscribe((payload) => {
      if (!payload) {
        return;
      }
      this.creatingStaff.set(true);
      this.adminService
        .createStaffUser(payload)
        .pipe(finalize(() => this.creatingStaff.set(false)))
        .subscribe((created) => {
          this.snackBar.open(`Staff user ${created.email} provisioned.`, 'Dismiss', {
            duration: 3500,
          });
          this.userPageIndex.set(0);
          this.loadUsers();
          this.loadAuditLogs();
        });
    });
  }

  loadAuditLogs(): void {
    if (!this.adminService.listAuditLogs) {
      return;
    }
    const raw = this.auditFilterForm.getRawValue();
    const parsedActor = raw.actorUserId.trim() ? Number(raw.actorUserId.trim()) : null;
    this.loadingAuditLogs.set(true);
    this.adminService
      .listAuditLogs({
        entityType: raw.entityType,
        action: raw.action,
        actorUserId: parsedActor !== null && !Number.isNaN(parsedActor) ? parsedActor : null,
        page: this.auditPageIndex(),
        size: this.auditPageSize(),
      })
      .pipe(finalize(() => this.loadingAuditLogs.set(false)))
      .subscribe((page) => this.auditPage.set(page));
  }

  applyAuditFilters(): void {
    this.auditPageIndex.set(0);
    this.loadAuditLogs();
  }

  resetAuditFilters(): void {
    this.auditFilterForm.reset({ entityType: '', action: '', actorUserId: '' });
    this.auditPageIndex.set(0);
    this.loadAuditLogs();
  }

  onAuditPageChange(event: PageEvent): void {
    this.auditPageIndex.set(event.pageIndex);
    this.auditPageSize.set(event.pageSize);
    this.loadAuditLogs();
  }

  protected formatAuditValue(value: unknown): string {
    if (value === null || value === undefined) {
      return '—';
    }
    if (typeof value === 'string' || typeof value === 'number' || typeof value === 'boolean') {
      return String(value);
    }
    return JSON.stringify(value);
  }

  onUsersPageChange(event: PageEvent): void {
    this.userPageIndex.set(event.pageIndex);
    this.userPageSize.set(event.pageSize);
    this.loadUsers();
  }

  selectedRolesFor(user: AdminUser): string[] {
    return this.roleDrafts()[user.id] ?? user.roles;
  }

  onUserRolesDraftChange(userId: number, roles: string[]): void {
    this.roleDrafts.update((drafts) => ({
      ...drafts,
      [userId]: [...roles],
    }));
  }

  hasRoleChanges(user: AdminUser): boolean {
    const draft = [...this.selectedRolesFor(user)].sort();
    const current = [...user.roles].sort();
    if (draft.length !== current.length) {
      return true;
    }
    return draft.some((role, idx) => role !== current[idx]);
  }

  isCurrentUser(userId: number): boolean {
    return this.authService?.currentUser()?.id === userId;
  }

  saveUserRoles(user: AdminUser): void {
    if (this.savingRolesUserId() === user.id) {
      return;
    }
    const roles = this.selectedRolesFor(user);
    if (roles.length === 0) {
      this.snackBar.open('Select at least one role before saving.', 'Dismiss', { duration: 3500 });
      return;
    }
    if (this.isCurrentUser(user.id) && !roles.includes('ADMIN')) {
      this.snackBar.open('You cannot remove your own ADMIN role.', 'Dismiss', { duration: 4000 });
      return;
    }

    this.savingRolesUserId.set(user.id);
    this.adminService
      .updateUserRoles(user.id, roles)
      .pipe(finalize(() => this.savingRolesUserId.set(null)))
      .subscribe((updated) => {
        this.replaceUserRow(updated);
        this.snackBar.open(`Updated roles for ${updated.fullName}.`, 'Dismiss', { duration: 3500 });
      });
  }

  updateUserStatus(user: AdminUser, targetStatus: 'ACTIVE' | 'DISABLED'): void {
    if (this.updatingUserStatusId() === user.id) {
      return;
    }
    if (this.isCurrentUser(user.id) && targetStatus === 'DISABLED') {
      this.snackBar.open('You cannot disable your own account.', 'Dismiss', { duration: 4000 });
      return;
    }

    this.updatingUserStatusId.set(user.id);
    this.adminService
      .updateUserStatus(user.id, targetStatus)
      .pipe(finalize(() => this.updatingUserStatusId.set(null)))
      .subscribe((updated) => {
        this.replaceUserRow(updated);
        const actionLabel = targetStatus === 'ACTIVE' ? 'activated/unlocked' : 'disabled';
        this.snackBar.open(`Account for ${updated.fullName} ${actionLabel}.`, 'Dismiss', {
          duration: 3500,
        });
        this.loadUsers();
        this.loadAuditLogs();
      });
  }

  protected userStatusPillClass(status: string): string {
    switch (status) {
      case 'ACTIVE':
        return 'crm-pill crm-pill--success';
      case 'LOCKED':
        return 'crm-pill crm-pill--warn';
      case 'DISABLED':
        return 'crm-pill crm-pill--danger';
      default:
        return 'crm-pill crm-pill--neutral';
    }
  }

  private applyUsersPage(page: AdminUserPage): void {
    this.usersPage.set(page);
    const nextDrafts: Record<number, string[]> = {};
    for (const user of page.content) {
      nextDrafts[user.id] = [...user.roles];
    }
    this.roleDrafts.set(nextDrafts);
  }

  private replaceUserRow(updated: AdminUser): void {
    this.usersPage.update((page) => ({
      ...page,
      content: page.content.map((item) => (item.id === updated.id ? updated : item)),
    }));
    this.roleDrafts.update((drafts) => ({
      ...drafts,
      [updated.id]: [...updated.roles],
    }));
  }
}
