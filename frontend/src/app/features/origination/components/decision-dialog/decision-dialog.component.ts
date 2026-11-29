import { DecimalPipe } from '@angular/common';
import { Component, inject } from '@angular/core';
import { AbstractControl, FormBuilder, ReactiveFormsModule, ValidationErrors, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { LoanApplication } from '../../models/loan-application.model';

export interface DecisionDialogData {
  application: LoanApplication;
  mode: 'APPROVE' | 'REJECT';
}

export interface DecisionDialogResult {
  confirmed: true;
  reason?: string;
}

function nonBlankValidator(control: AbstractControl<string>): ValidationErrors | null {
  return control.value && control.value.trim().length > 0 ? null : { required: true };
}

@Component({
  selector: 'app-decision-dialog',
  imports: [
    DecimalPipe,
    ReactiveFormsModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatButtonModule,
  ],
  template: `
    <h2 mat-dialog-title>
      {{ isReject ? 'Reject Application' : 'Approve Application' }}
    </h2>

    <mat-dialog-content class="dialog-body">
      <p>
        <strong>{{ data.application.applicationNumber }}</strong> —
        {{ data.application.productName }} ({{ data.application.requestedAmount | number: '1.2-2' }})
      </p>

      @if (isReject) {
        <form [formGroup]="form" class="dialog-form">
          <mat-form-field appearance="outline">
            <mat-label>Rejection Reason</mat-label>
            <textarea matInput rows="3" formControlName="reason"></textarea>
            @if (form.controls.reason.hasError('required') && form.controls.reason.touched) {
              <mat-error>Rejection reason is required</mat-error>
            } @else if (form.controls.reason.hasError('maxlength')) {
              <mat-error>Reason must not exceed 500 characters</mat-error>
            }
          </mat-form-field>
        </form>
      } @else {
        <p>Confirm approval of this reviewed application?</p>
      }
    </mat-dialog-content>

    <mat-dialog-actions align="end">
      <button mat-button type="button" (click)="cancel()">Cancel</button>
      <button
        mat-flat-button
        [color]="isReject ? 'warn' : 'primary'"
        type="button"
        (click)="confirm()"
      >
        {{ isReject ? 'Confirm Reject' : 'Confirm Approve' }}
      </button>
    </mat-dialog-actions>
  `,
  styles: `
    .dialog-body {
      min-width: 340px;
    }
    .dialog-form {
      display: flex;
      flex-direction: column;
      margin-top: 8px;
    }
  `,
})
export class DecisionDialogComponent {
  private readonly fb = inject(FormBuilder);
  private readonly dialogRef = inject(MatDialogRef<DecisionDialogComponent, DecisionDialogResult>);
  protected readonly data = inject<DecisionDialogData>(MAT_DIALOG_DATA);

  protected readonly isReject = this.data.mode === 'REJECT';

  protected readonly form = this.fb.nonNullable.group({
    reason: [
      '',
      this.isReject ? [Validators.required, nonBlankValidator, Validators.maxLength(500)] : [],
    ],
  });

  cancel(): void {
    this.dialogRef.close();
  }

  confirm(): void {
    if (this.isReject) {
      if (this.form.invalid) {
        this.form.markAllAsTouched();
        return;
      }
      this.dialogRef.close({
        confirmed: true,
        reason: this.form.controls.reason.value.trim(),
      });
      return;
    }
    this.dialogRef.close({ confirmed: true });
  }
}
