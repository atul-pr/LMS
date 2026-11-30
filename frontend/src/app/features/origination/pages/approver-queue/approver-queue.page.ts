import { DecimalPipe } from '@angular/common';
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
import {
  DecisionDialogComponent,
  DecisionDialogData,
  DecisionDialogResult,
} from '../../components/decision-dialog/decision-dialog.component';
import { LoanStatusChipComponent } from '../../components/loan-status-chip/loan-status-chip.component';
import { LoanApplication, LoanStatus } from '../../models/loan-application.model';
import { LoanApplicationService } from '../../services/loan-application.service';

@Component({
  selector: 'app-approver-queue-page',
  imports: [
    DecimalPipe,
    RouterLink,
    MatCardModule,
    MatTableModule,
    MatPaginatorModule,
    MatButtonModule,
    MatFormFieldModule,
    MatSelectModule,
    MatProgressSpinnerModule,
    LoanStatusChipComponent,
  ],
  templateUrl: './approver-queue.page.html',
  styleUrl: './approver-queue.page.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ApproverQueuePageComponent implements OnInit {
  private readonly applicationService = inject(LoanApplicationService);
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);

  protected readonly trackByApplication = (_index: number, item: LoanApplication): number =>
    item.id;

  protected readonly displayedColumns = [
    'applicationNumber',
    'productName',
    'requestedAmount',
    'kycResult',
    'creditScore',
    'status',
    'actions',
  ];
  protected readonly statuses: readonly LoanStatus[] = [
    'UNDER_REVIEW',
    'APPROVED',
    'REJECTED',
    'SUBMITTED',
  ];

  protected readonly applications = signal<LoanApplication[]>([]);
  protected readonly totalElements = signal(0);
  protected readonly pageIndex = signal(0);
  protected readonly pageSize = signal(10);
  protected readonly statusFilter = signal<LoanStatus | null>('UNDER_REVIEW');
  protected readonly loading = signal(false);

  protected readonly visibleExposure = computed(() =>
    this.applications().reduce((sum, item) => sum + item.requestedAmount, 0)
  );
  protected readonly underReviewCount = computed(
    () => this.applications().filter((item) => item.status === 'UNDER_REVIEW').length
  );
  protected readonly avgCreditScore = computed(() => {
    const scored = this.applications().filter((item) => typeof item.creditScore === 'number');
    if (scored.length === 0) {
      return null;
    }
    const total = scored.reduce((sum, item) => sum + (item.creditScore ?? 0), 0);
    return Math.round(total / scored.length);
  });

  ngOnInit(): void {
    this.loadQueue();
  }

  onStatusChange(status: LoanStatus | null): void {
    this.statusFilter.set(status);
    this.pageIndex.set(0);
    this.loadQueue();
  }

  onPageChange(event: PageEvent): void {
    this.pageIndex.set(event.pageIndex);
    this.pageSize.set(event.pageSize);
    this.loadQueue();
  }

  openDecisionDialog(application: LoanApplication, mode: 'APPROVE' | 'REJECT'): void {
    if (this.loading()) {
      return;
    }
    const ref = this.dialog.open<
      DecisionDialogComponent,
      DecisionDialogData,
      DecisionDialogResult
    >(DecisionDialogComponent, {
      data: { application, mode },
    });

    ref.afterClosed().subscribe((result) => {
      if (!result?.confirmed) {
        return;
      }

      this.loading.set(true);
      const decision$ =
        mode === 'APPROVE'
          ? this.applicationService.approve(application.id)
          : this.applicationService.reject(application.id, result.reason ?? '');

      decision$
        .pipe(finalize(() => this.loading.set(false)))
        .subscribe((updated) => {
          const verb = mode === 'APPROVE' ? 'approved' : 'rejected';
          this.snackBar.open(`Application ${updated.applicationNumber} ${verb}.`, 'Dismiss', {
            duration: 4000,
          });
          this.loadQueue();
        });
    });
  }

  private loadQueue(): void {
    this.loading.set(true);
    this.applicationService
      .list({
        status: this.statusFilter(),
        page: this.pageIndex(),
        size: this.pageSize(),
        sort: 'createdAt,asc',
      })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe((page) => {
        this.applications.set(page.content);
        this.totalElements.set(page.totalElements);
      });
  }
}
