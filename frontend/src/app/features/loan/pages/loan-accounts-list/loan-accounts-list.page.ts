import { DatePipe, DecimalPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, OnInit, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatChipsModule } from '@angular/material/chips';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatSelectModule } from '@angular/material/select';
import { MatTableModule } from '@angular/material/table';
import { RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { LoanAccount, LoanAccountStatus } from '../../models/loan-account.model';
import { LoanService } from '../../services/loan.service';

@Component({
  selector: 'app-loan-accounts-list-page',
  imports: [
    DatePipe,
    DecimalPipe,
    RouterLink,
    MatCardModule,
    MatTableModule,
    MatButtonModule,
    MatChipsModule,
    MatFormFieldModule,
    MatSelectModule,
    MatProgressSpinnerModule,
  ],
  templateUrl: './loan-accounts-list.page.html',
  styleUrl: './loan-accounts-list.page.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class LoanAccountsListPageComponent implements OnInit {
  private readonly loanService = inject(LoanService);

  protected readonly trackByAccount = (_index: number, item: LoanAccount): number => item.id;

  protected readonly displayedColumns = [
    'accountNumber',
    'principalAmount',
    'outstandingPrincipal',
    'outstandingInterest',
    'dpd',
    'nextDueDate',
    'status',
    'actions',
  ];

  protected readonly statuses: readonly LoanAccountStatus[] = [
    'ACTIVE',
    'DELINQUENT',
    'CLOSED',
    'WRITTEN_OFF',
  ];

  protected readonly accounts = signal<LoanAccount[]>([]);
  protected readonly nextCursor = signal<string | null>(null);
  protected readonly hasNext = signal(false);
  protected readonly statusFilter = signal<LoanAccountStatus | null>(null);
  protected readonly loading = signal(false);
  protected readonly loadingMore = signal(false);

  ngOnInit(): void {
    this.loadFirstPage();
  }

  onStatusChange(status: LoanAccountStatus | null): void {
    this.statusFilter.set(status);
    this.loadFirstPage();
  }

  loadFirstPage(): void {
    this.loading.set(true);
    this.nextCursor.set(null);
    this.loanService
      .listAccountsCursor({
        status: this.statusFilter(),
        size: 20,
      })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe((page) => {
        this.accounts.set(page.content);
        this.nextCursor.set(page.nextCursor);
        this.hasNext.set(page.hasNext);
      });
  }

  loadMore(): void {
    const cursor = this.nextCursor();
    if (!cursor || !this.hasNext() || this.loadingMore()) {
      return;
    }

    this.loadingMore.set(true);
    this.loanService
      .listAccountsCursor({
        status: this.statusFilter(),
        cursor,
        size: 20,
      })
      .pipe(finalize(() => this.loadingMore.set(false)))
      .subscribe((page) => {
        this.accounts.update((existing) => [...existing, ...page.content]);
        this.nextCursor.set(page.nextCursor);
        this.hasNext.set(page.hasNext);
      });
  }
}
