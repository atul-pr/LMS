import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import {
  AbstractControl,
  FormBuilder,
  ReactiveFormsModule,
  ValidationErrors,
  Validators,
} from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { RoleName } from '../../../../core/auth/auth.models';
import { CreateStaffUserRequest } from '../../models/admin.model';

const STAFF_ROLES: readonly RoleName[] = ['LOAN_OFFICER', 'APPROVER', 'ADMIN'];

function atLeastOneStaffRole(control: AbstractControl<string[]>): ValidationErrors | null {
  const roles = control.value ?? [];
  return roles.some((r) => STAFF_ROLES.includes(r as RoleName)) ? null : { staffRoleRequired: true };
}

@Component({
  selector: 'app-create-staff-dialog',
  imports: [
    ReactiveFormsModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatButtonModule,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2 mat-dialog-title>Provision Internal Staff Account</h2>

    <mat-dialog-content class="staff-dialog-body">
      <p class="staff-dialog-hint">
        Create an employee login directly into TrueDue IAM without self-service customer registration.
      </p>

      <form [formGroup]="form" class="staff-dialog-form">
        <mat-form-field appearance="outline">
          <mat-label>Full Name</mat-label>
          <input matInput formControlName="fullName" placeholder="e.g. Kavita Deshmukh" />
        </mat-form-field>

        <mat-form-field appearance="outline">
          <mat-label>Corporate Email</mat-label>
          <input matInput type="email" formControlName="email" placeholder="name@truedue.test" />
        </mat-form-field>

        <mat-form-field appearance="outline">
          <mat-label>Temporary Password</mat-label>
          <input matInput type="password" formControlName="temporaryPassword" />
          <mat-hint>Minimum 8 characters</mat-hint>
        </mat-form-field>

        <mat-form-field appearance="outline">
          <mat-label>Staff Roles</mat-label>
          <mat-select multiple formControlName="roles">
            @for (role of availableRoles; track role) {
              <mat-option [value]="role">{{ role }}</mat-option>
            }
          </mat-select>
          @if (form.controls.roles.hasError('staffRoleRequired') && form.controls.roles.touched) {
            <mat-error>Select at least one staff role (LOAN_OFFICER, APPROVER, or ADMIN)</mat-error>
          }
        </mat-form-field>
      </form>
    </mat-dialog-content>

    <mat-dialog-actions align="end">
      <button mat-button type="button" (click)="cancel()">Cancel</button>
      <button
        mat-flat-button
        color="primary"
        type="button"
        [disabled]="form.invalid"
        (click)="confirm()"
      >
        Create Staff User
      </button>
    </mat-dialog-actions>
  `,
  styles: `
    .staff-dialog-body {
      min-width: 360px;
    }
    .staff-dialog-hint {
      margin: 0 0 12px;
      font-size: 0.85rem;
      color: var(--crm-text-muted);
    }
    .staff-dialog-form {
      display: flex;
      flex-direction: column;
      gap: 10px;
    }
  `,
})
export class CreateStaffDialogComponent {
  private readonly fb = inject(FormBuilder);
  private readonly dialogRef = inject(
    MatDialogRef<CreateStaffDialogComponent, CreateStaffUserRequest>
  );

  protected readonly availableRoles: RoleName[] = ['LOAN_OFFICER', 'APPROVER', 'ADMIN', 'CUSTOMER'];

  protected readonly form = this.fb.nonNullable.group({
    fullName: ['', [Validators.required, Validators.maxLength(150)]],
    email: ['', [Validators.required, Validators.email, Validators.maxLength(255)]],
    temporaryPassword: ['', [Validators.required, Validators.minLength(8), Validators.maxLength(128)]],
    roles: [['LOAN_OFFICER'] as string[], [Validators.required, atLeastOneStaffRole]],
  });

  cancel(): void {
    this.dialogRef.close();
  }

  confirm(): void {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const raw = this.form.getRawValue();
    this.dialogRef.close({
      fullName: raw.fullName.trim(),
      email: raw.email.trim(),
      temporaryPassword: raw.temporaryPassword,
      roles: raw.roles,
    });
  }
}
