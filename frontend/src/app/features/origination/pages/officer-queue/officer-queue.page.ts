import { DatePipe, DecimalPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatSelectModule } from '@angular/material/select';
import { MatTableModule } from '@angular/material/table';
import { RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { LoanStatusChipComponent } from '../../components/loan-status-chip/loan-status-chip.component';
import { LoanApplication, LoanStatus } from '../../models/loan-application.model';
import { LoanApplicationService } from '../../services/loan-application.service';

@Component({
  selector: 'app-officer-queue-page',
  imports: [
    DatePipe,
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
  templateUrl: './officer-queue.page.html',
  styleUrl: './officer-queue.page.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class OfficerQueuePageComponent implements OnInit {
  private readonly applicationService = inject(LoanApplicationService);

  protected readonly trackByApplication = (_index: number, item: LoanApplication): number =>
    item.id;

  protected readonly displayedColumns = [
    'applicationNumber',
    'customerId',
    'productName',
    'requestedAmount',
    'tenureMonths',
    'status',
    'submittedAt',
    'actions',
  ];
  protected readonly statuses: readonly LoanStatus[] = [
    'SUBMITTED',
    'UNDER_REVIEW',
    'APPROVED',
    'REJECTED',
    'DRAFT',
  ];

  protected readonly applications = signal<LoanApplication[]>([]);
  protected readonly totalElements = signal(0);
  protected readonly pageIndex = signal(0);
  protected readonly pageSize = signal(10);
  protected readonly statusFilter = signal<LoanStatus | null>('SUBMITTED');
  protected readonly loading = signal(false);

  protected readonly visibleVolume = computed(() =>
    this.applications().reduce((sum, item) => sum + item.requestedAmount, 0)
  );
  protected readonly submittedCount = computed(
    () => this.applications().filter((item) => item.status === 'SUBMITTED').length
  );
  protected readonly underReviewCount = computed(
    () => this.applications().filter((item) => item.status === 'UNDER_REVIEW').length
  );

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
