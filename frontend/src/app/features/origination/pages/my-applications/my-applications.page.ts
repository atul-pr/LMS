import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatChipsModule } from '@angular/material/chips';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTableModule } from '@angular/material/table';
import { RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { AuditLogEntry } from '../../models/audit-log.model';
import { LoanApplication, LoanStatus } from '../../models/loan-application.model';
import { LoanApplicationService } from '../../services/loan-application.service';

@Component({
  selector: 'app-my-applications-page',
  imports: [
    DatePipe,
    DecimalPipe,
    RouterLink,
    MatCardModule,
    MatTableModule,
    MatPaginatorModule,
    MatChipsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatSelectModule,
    MatProgressSpinnerModule,
  ],
  templateUrl: './my-applications.page.html',
  styleUrl: './my-applications.page.scss',
})
export class MyApplicationsPageComponent implements OnInit {
  private readonly applicationService = inject(LoanApplicationService);
  private readonly snackBar = inject(MatSnackBar);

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

  statusChipClass(status: LoanStatus): string {
    return `status-chip status-chip--${status.toLowerCase()}`;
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
