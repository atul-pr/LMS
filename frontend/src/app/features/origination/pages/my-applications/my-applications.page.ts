import { ScrollingModule } from '@angular/cdk/scrolling';
import { DatePipe, DecimalPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTableModule } from '@angular/material/table';
import { RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { ConfirmCancelDialogComponent } from '../../components/confirm-cancel-dialog/confirm-cancel-dialog.component';
import { LoanStatusChipComponent } from '../../components/loan-status-chip/loan-status-chip.component';
import { AuditLogEntry } from '../../models/audit-log.model';
import { LoanApplication, LoanStatus } from '../../models/loan-application.model';
import { LoanApplicationService } from '../../services/loan-application.service';

@Component({
  selector: 'app-my-applications-page',
  imports: [
    DatePipe,
    DecimalPipe,
    RouterLink,
    ScrollingModule,
    MatCardModule,
    MatTableModule,
    MatPaginatorModule,
    MatButtonModule,
    MatFormFieldModule,
    MatSelectModule,
    MatProgressSpinnerModule,
    LoanStatusChipComponent,
  ],
  templateUrl: './my-applications.page.html',
  styleUrl: './my-applications.page.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MyApplicationsPageComponent implements OnInit {
  private readonly applicationService = inject(LoanApplicationService);
  private readonly dialog = inject(MatDialog, { optional: true });
  private readonly snackBar = inject(MatSnackBar);

  protected readonly trackByApplication = (_index: number, item: LoanApplication): number =>
    item.id;
  protected readonly trackByHistoryEntry = (_index: number, item: AuditLogEntry): number =>
    item.id;
  protected readonly virtualHistoryThreshold = 20;

  protected readonly displayedColumns = [
    'applicationNumber',
    'productName',
    'requestedAmount',
    'tenureMonths',
    'status',
    'createdAt',
    'actions',
  ];
  protected readonly statuses: readonly LoanStatus[] = [
    'DRAFT',
    'SUBMITTED',
    'UNDER_REVIEW',
    'APPROVED',
    'REJECTED',
    'CANCELLED',
  ];

  protected readonly applications = signal<LoanApplication[]>([]);
  protected readonly totalElements = signal(0);
  protected readonly pageIndex = signal(0);
  protected readonly pageSize = signal(10);
  protected readonly statusFilter = signal<LoanStatus | null>(null);
  protected readonly loading = signal(false);

  protected readonly selectedApplication = signal<LoanApplication | null>(null);
  protected readonly historyEntries = signal<AuditLogEntry[]>([]);
  protected readonly loadingHistory = signal(false);

  protected readonly pageVolume = computed(() =>
    this.applications().reduce((sum, item) => sum + item.requestedAmount, 0)
  );
  protected readonly inFlightCount = computed(
    () =>
      this.applications().filter(
        (item) => item.status === 'SUBMITTED' || item.status === 'UNDER_REVIEW'
      ).length
  );
  protected readonly approvedOrDisbursedCount = computed(
    () =>
      this.applications().filter(
        (item) => item.status === 'APPROVED' || item.status === 'DISBURSED'
      ).length
  );

  ngOnInit(): void {
    this.loadApplications();
  }

  onStatusChange(status: LoanStatus | null): void {
    this.statusFilter.set(status);
    this.pageIndex.set(0);
    this.loadApplications();
  }

  onPageChange(event: PageEvent): void {
    this.pageIndex.set(event.pageIndex);
    this.pageSize.set(event.pageSize);
    this.loadApplications();
  }

  submitDraft(application: LoanApplication): void {
    if (this.loading()) {
      return;
    }
    this.loading.set(true);
    this.applicationService
      .submit(application.id)
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe((updated) => {
        this.snackBar.open(`Application ${updated.applicationNumber} submitted.`, 'Dismiss', {
          duration: 4000,
        });
        this.loadApplications();
      });
  }

  canCancel(application: LoanApplication): boolean {
    return application.status === 'DRAFT' || application.status === 'SUBMITTED';
  }

  cancelApplication(application: LoanApplication): void {
    if (!this.canCancel(application) || this.loading() || !this.applicationService.cancel) {
      return;
    }
    if (!this.dialog) {
      this.performCancel(application);
      return;
    }
    const ref = this.dialog.open<ConfirmCancelDialogComponent, LoanApplication, boolean>(
      ConfirmCancelDialogComponent,
      { data: application }
    );
    ref.afterClosed().subscribe((confirmed) => {
      if (confirmed) {
        this.performCancel(application);
      }
    });
  }

  private performCancel(application: LoanApplication): void {
    this.loading.set(true);
    this.applicationService
      .cancel(application.id)
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe((updated) => {
        this.snackBar.open(`Application ${updated.applicationNumber} cancelled.`, 'Dismiss', {
          duration: 4000,
        });
        this.loadApplications();
      });
  }

  viewHistory(application: LoanApplication): void {
    this.selectedApplication.set(application);
    this.loadingHistory.set(true);
    this.applicationService
      .getHistory(application.id)
      .pipe(finalize(() => this.loadingHistory.set(false)))
      .subscribe((entries) => this.historyEntries.set(entries));
  }

  closeHistory(): void {
    this.selectedApplication.set(null);
    this.historyEntries.set([]);
  }

  private loadApplications(): void {
    this.loading.set(true);
    this.applicationService
      .list({
        status: this.statusFilter(),
        page: this.pageIndex(),
        size: this.pageSize(),
        sort: 'createdAt,desc',
      })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe((page) => {
        this.applications.set(page.content);
        this.totalElements.set(page.totalElements);
      });
  }
}
