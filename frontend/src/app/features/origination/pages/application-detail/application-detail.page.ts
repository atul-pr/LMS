import { ScrollingModule } from '@angular/cdk/scrolling';
import { DatePipe, DecimalPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatDialog } from '@angular/material/dialog';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatSnackBar } from '@angular/material/snack-bar';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Observable, finalize, forkJoin } from 'rxjs';
import { AuthService } from '../../../../core/auth/auth.service';
import { triggerBlobDownload } from '../../../../shared/utils/file-download.util';
import { LoanService } from '../../../loan/services/loan.service';
import { ConfirmCancelDialogComponent } from '../../components/confirm-cancel-dialog/confirm-cancel-dialog.component';
import {
  DecisionDialogComponent,
  DecisionDialogData,
  DecisionDialogResult,
} from '../../components/decision-dialog/decision-dialog.component';
import { LoanStatusChipComponent } from '../../components/loan-status-chip/loan-status-chip.component';
import { AuditLogEntry } from '../../models/audit-log.model';
import { LoanApplication } from '../../models/loan-application.model';
import { LoanApplicationService } from '../../services/loan-application.service';

@Component({
  selector: 'app-application-detail-page',
  imports: [
    DatePipe,
    DecimalPipe,
    RouterLink,
    ScrollingModule,
    MatCardModule,
    MatButtonModule,
    MatProgressSpinnerModule,
    LoanStatusChipComponent,
  ],
  templateUrl: './application-detail.page.html',
  styleUrl: './application-detail.page.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ApplicationDetailPageComponent implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly applicationService = inject(LoanApplicationService);
  private readonly loanService = inject(LoanService);
  private readonly authService = inject(AuthService);
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);

  protected readonly trackByHistoryEntry = (_index: number, item: AuditLogEntry): number =>
    item.id;
  protected readonly virtualHistoryThreshold = 20;

  protected readonly application = signal<LoanApplication | null>(null);
  protected readonly history = signal<AuditLogEntry[]>([]);
  protected readonly loading = signal(true);
  protected readonly actionInProgress = signal(false);
  protected readonly downloadingLetter = signal(false);

  protected readonly canEditOrSubmit = computed(
    () => this.application()?.status === 'DRAFT' && this.authService.hasAnyRole(['CUSTOMER'])
  );

  protected readonly canStartReview = computed(
    () =>
      this.application()?.status === 'SUBMITTED' && this.authService.hasAnyRole(['LOAN_OFFICER'])
  );

  protected readonly canDecide = computed(
    () =>
      this.application()?.status === 'UNDER_REVIEW' && this.authService.hasAnyRole(['APPROVER'])
  );

  protected readonly canDisburse = computed(
    () =>
      this.application()?.status === 'APPROVED' &&
      this.authService.hasAnyRole(['LOAN_OFFICER', 'APPROVER', 'ADMIN'])
  );

  protected readonly canCancel = computed(() => {
    const status = this.application()?.status;
    return (
      (status === 'DRAFT' || status === 'SUBMITTED') &&
      this.authService.hasAnyRole(['CUSTOMER', 'ADMIN'])
    );
  });

  protected readonly canDownloadSanctionLetter = computed(() => {
    const status = this.application()?.status;
    return status === 'APPROVED' || status === 'DISBURSED';
  });

  protected readonly backRoute = computed(() => {
    if (this.authService.hasAnyRole(['LOAN_OFFICER'])) {
      return '/origination/officer/queue';
    }
    if (this.authService.hasAnyRole(['APPROVER'])) {
      return '/origination/approver/queue';
    }
    if (this.authService.hasAnyRole(['CUSTOMER'])) {
      return '/origination/applications';
    }
    return this.authService.homeRouteForCurrentUser();
  });

  ngOnInit(): void {
    const idParam = this.route.snapshot.paramMap.get('id');
    const id = Number(idParam);
    if (!idParam || Number.isNaN(id)) {
      this.loading.set(false);
      return;
    }
    this.loadDetails(id);
  }

  submitApplication(): void {
    const app = this.application();
    if (!app || !this.canEditOrSubmit() || this.actionInProgress()) {
      return;
    }
    this.executeAction(
      this.applicationService.submit(app.id),
      (updated) => `Application ${updated.applicationNumber} submitted.`
    );
  }

  cancelApplication(): void {
    const app = this.application();
    if (!app || !this.canCancel() || this.actionInProgress() || !this.applicationService.cancel) {
      return;
    }
    const ref = this.dialog.open<ConfirmCancelDialogComponent, LoanApplication, boolean>(
      ConfirmCancelDialogComponent,
      { data: app }
    );
    ref.afterClosed().subscribe((confirmed) => {
      if (!confirmed) {
        return;
      }
      this.executeAction(
        this.applicationService.cancel(app.id),
        (updated) => `Application ${updated.applicationNumber} cancelled.`
      );
    });
  }

  startReview(): void {
    const app = this.application();
    if (!app || !this.canStartReview() || this.actionInProgress()) {
      return;
    }
    this.executeAction(
      this.applicationService.startReview(app.id),
      (updated) =>
        `Review started (KYC: ${updated.kycResult ?? 'N/A'}, Score: ${updated.creditScore ?? 'N/A'}).`
    );
  }

  openDecisionDialog(mode: 'APPROVE' | 'REJECT'): void {
    const app = this.application();
    if (!app || !this.canDecide() || this.actionInProgress()) {
      return;
    }

    const ref = this.dialog.open<
      DecisionDialogComponent,
      DecisionDialogData,
      DecisionDialogResult
    >(DecisionDialogComponent, {
      data: { application: app, mode },
    });

    ref.afterClosed().subscribe((result) => {
      if (!result?.confirmed) {
        return;
      }
      const action$ =
        mode === 'APPROVE'
          ? this.applicationService.approve(app.id)
          : this.applicationService.reject(app.id, result.reason ?? '');
      const verb = mode === 'APPROVE' ? 'approved' : 'rejected';
      this.executeAction(action$, (updated) => `Application ${updated.applicationNumber} ${verb}.`);
    });
  }

  disburseApplication(): void {
    const app = this.application();
    if (!app || !this.canDisburse() || this.actionInProgress()) {
      return;
    }

    this.actionInProgress.set(true);
    this.loanService
      .disburse(app.id)
      .pipe(finalize(() => this.actionInProgress.set(false)))
      .subscribe({
        next: (account) => {
          this.snackBar.open(`Loan account ${account.accountNumber} disbursed.`, 'Dismiss', {
            duration: 4500,
          });
          void this.router.navigate(['/loan/accounts', account.id]);
        },
        error: () => {
          this.loadDetails(app.id);
        },
      });
  }

  downloadSanctionLetter(): void {
    const app = this.application();
    if (!app || !this.canDownloadSanctionLetter() || this.downloadingLetter()) {
      return;
    }
    this.downloadingLetter.set(true);
    this.applicationService
      .downloadSanctionLetter(app.id)
      .pipe(finalize(() => this.downloadingLetter.set(false)))
      .subscribe((blob) => {
        triggerBlobDownload(blob, `sanction-letter-${app.applicationNumber}.pdf`);
      });
  }

  private executeAction(
    action$: Observable<LoanApplication>,
    messageFactory: (updated: LoanApplication) => string
  ): void {
    this.actionInProgress.set(true);
    action$
      .pipe(finalize(() => this.actionInProgress.set(false)))
      .subscribe({
        next: (updated) => {
          this.application.set(updated);
          this.snackBar.open(messageFactory(updated), 'Dismiss', { duration: 4500 });
          this.applicationService.getHistory(updated.id).subscribe((entries) => {
            this.history.set(entries);
          });
        },
        error: () => {
          // Error snackbar is handled globally by errorInterceptor; refresh state on conflict/denial.
          const current = this.application();
          if (current) {
            this.loadDetails(current.id);
          }
        },
      });
  }

  private loadDetails(id: number): void {
    this.loading.set(true);
    forkJoin({
      application: this.applicationService.getById(id),
      history: this.applicationService.getHistory(id),
    })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: ({ application, history }) => {
          this.application.set(application);
          this.history.set(history);
        },
        error: () => {
          this.application.set(null);
          this.history.set([]);
        },
      });
  }
}
