import { DatePipe, DecimalPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, OnInit, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatChipsModule } from '@angular/material/chips';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatTableModule } from '@angular/material/table';
import { RouterLink } from '@angular/router';
import { finalize, forkJoin } from 'rxjs';
import { BucketChartComponent } from '../../components/bucket-chart/bucket-chart.component';
import {
  BucketMetric,
  MonitoringSummary,
  RiskyAccount,
} from '../../models/monitoring.model';
import { MonitoringService } from '../../services/monitoring.service';

@Component({
  selector: 'app-monitoring-dashboard-page',
  imports: [
    DatePipe,
    DecimalPipe,
    RouterLink,
    MatCardModule,
    MatButtonModule,
    MatChipsModule,
    MatTableModule,
    MatPaginatorModule,
    MatProgressSpinnerModule,
    BucketChartComponent,
  ],
  templateUrl: './monitoring-dashboard.page.html',
  styleUrl: './monitoring-dashboard.page.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MonitoringDashboardPageComponent implements OnInit {
  private readonly monitoringService = inject(MonitoringService);

  protected readonly trackByRiskyAccount = (_index: number, item: RiskyAccount): number =>
    item.loanAccountId;

  protected readonly summary = signal<MonitoringSummary | null>(null);
  protected readonly buckets = signal<BucketMetric[]>([]);
  protected readonly riskyAccounts = signal<RiskyAccount[]>([]);
  protected readonly totalRiskyElements = signal(0);
  protected readonly pageIndex = signal(0);
  protected readonly pageSize = signal(10);

  protected readonly loading = signal(true);
  protected readonly tableLoading = signal(false);
  protected readonly errorMessage = signal<string | null>(null);

  protected readonly displayedColumns = [
    'riskRank',
    'accountNumber',
    'dpd',
    'classification',
    'overdueAmount',
    'totalOutstanding',
    'nextDueDate',
  ];

  ngOnInit(): void {
    this.loadDashboard();
  }

  loadDashboard(): void {
    this.loading.set(true);
    this.errorMessage.set(null);

    forkJoin({
      summary: this.monitoringService.getSummary(),
      buckets: this.monitoringService.getBuckets(),
      risky: this.monitoringService.getRiskyAccounts(this.pageIndex(), this.pageSize()),
    })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: ({ summary, buckets, risky }) => {
          this.summary.set(summary);
          this.buckets.set(buckets);
          this.riskyAccounts.set(risky.content);
          this.totalRiskyElements.set(risky.totalElements);
        },
        error: () => {
          this.errorMessage.set('Unable to load monitoring metrics. Please try again.');
        },
      });
  }

  onPageChange(event: PageEvent): void {
    this.pageIndex.set(event.pageIndex);
    this.pageSize.set(event.pageSize);
    this.tableLoading.set(true);
    this.errorMessage.set(null);

    this.monitoringService
      .getRiskyAccounts(event.pageIndex, event.pageSize)
      .pipe(finalize(() => this.tableLoading.set(false)))
      .subscribe({
        next: (page) => {
          this.riskyAccounts.set(page.content);
          this.totalRiskyElements.set(page.totalElements);
        },
        error: () => {
          this.errorMessage.set('Unable to load risky accounts page.');
        },
      });
  }

  protected chipClass(classification: string): string {
    return `risk-chip risk-chip--${classification.toLowerCase()}`;
  }
}
