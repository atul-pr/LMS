import { DecimalPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { LoanApplication } from '../../models/loan-application.model';

@Component({
  selector: 'app-confirm-cancel-dialog',
  imports: [DecimalPipe, MatDialogModule, MatButtonModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2 mat-dialog-title>Cancel Loan Application</h2>

    <mat-dialog-content class="cancel-dialog-body">
      <p>
        Cancel <strong class="crm-mono">{{ application.applicationNumber }}</strong>
        ({{ application.productName }} &bull; {{ application.requestedAmount | number: '1.2-2' }})?
      </p>
      <p class="cancel-note">
        Once cancelled, the application is permanently withdrawn and cannot be submitted or reviewed.
      </p>
    </mat-dialog-content>

    <mat-dialog-actions align="end">
      <button mat-button type="button" (click)="close(false)">Keep Application</button>
      <button mat-flat-button color="warn" type="button" (click)="close(true)">
        Confirm Cancel
      </button>
    </mat-dialog-actions>
  `,
  styles: `
    .cancel-dialog-body {
      min-width: 340px;
    }
    .cancel-note {
      font-size: 0.85rem;
      color: var(--crm-text-muted);
    }
  `,
})
export class ConfirmCancelDialogComponent {
  private readonly dialogRef = inject(MatDialogRef<ConfirmCancelDialogComponent, boolean>);
  protected readonly application = inject<LoanApplication>(MAT_DIALOG_DATA);

  close(confirmed: boolean): void {
    this.dialogRef.close(confirmed);
  }
}
