import { DatePipe, DecimalPipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, OnInit, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatSnackBar } from '@angular/material/snack-bar';
import { RouterLink, ActivatedRoute } from '@angular/router';
import { finalize } from 'rxjs';
import { AuthService } from '../../../../core/auth/auth.service';
import { CustomerProfile } from '../../models/customer.model';
import { CustomerService } from '../../services/customer.service';

@Component({
  selector: 'app-customer-profile-page',
  imports: [
    DatePipe,
    DecimalPipe,
    ReactiveFormsModule,
    RouterLink,
    MatCardModule,
    MatFormFieldModule,
    MatInputModule,
    MatButtonModule,
    MatProgressSpinnerModule,
  ],
  templateUrl: './customer-profile.page.html',
  styleUrl: './customer-profile.page.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class CustomerProfilePageComponent implements OnInit {
  private readonly fb = inject(FormBuilder);
  private readonly customerService = inject(CustomerService);
  private readonly authService = inject(AuthService);
  private readonly route = inject(ActivatedRoute, { optional: true });
  private readonly snackBar = inject(MatSnackBar);

  protected readonly loading = signal(true);
  protected readonly saving = signal(false);
  protected readonly profile = signal<CustomerProfile | null>(null);
  protected readonly loadError = signal<string | null>(null);
  protected readonly viewedCustomerId = signal<number | null>(null);
  protected readonly isStaffViewer = signal(false);

  protected readonly form = this.fb.nonNullable.group({
    fullName: ['', [Validators.required, Validators.maxLength(150)]],
    email: ['', [Validators.required, Validators.email, Validators.maxLength(255)]],
    phone: [
      '',
      [Validators.required, Validators.minLength(7), Validators.maxLength(20), Validators.pattern(/^[+0-9()\-\s]{7,20}$/)],
    ],
    nationalIdMasked: ['', [Validators.required, Validators.minLength(4), Validators.maxLength(32)]],
    dateOfBirth: ['', [Validators.required]],
    monthlyIncome: [null as unknown as number, [Validators.required, Validators.min(0)]],
  });

  ngOnInit(): void {
    const idParam = this.route?.snapshot?.paramMap?.get('id');
    const parsedId = idParam ? Number(idParam) : null;
    if (parsedId !== null && !Number.isNaN(parsedId)) {
      this.viewedCustomerId.set(parsedId);
      this.isStaffViewer.set(true);
    } else {
      const user = this.authService.currentUser();
      if (user) {
        this.form.patchValue({
          fullName: user.fullName,
          email: user.email,
        });
      }
    }
    this.loadProfile();
  }

  submit(): void {
    if (this.form.invalid || this.saving()) {
      this.form.markAllAsTouched();
      return;
    }

    const raw = this.form.getRawValue();
    this.saving.set(true);
    this.customerService
      .createProfile({
        fullName: raw.fullName.trim(),
        email: raw.email.trim(),
        phone: raw.phone.trim(),
        nationalIdMasked: raw.nationalIdMasked.trim(),
        dateOfBirth: raw.dateOfBirth,
        monthlyIncome: Number(raw.monthlyIncome),
      })
      .pipe(finalize(() => this.saving.set(false)))
      .subscribe((created) => {
        this.profile.set(created);
        this.snackBar.open('Customer KYC profile saved.', 'Dismiss', { duration: 4000 });
      });
  }

  loadProfile(): void {
    this.loading.set(true);
    this.loadError.set(null);

    const customerId = this.viewedCustomerId();
    const request$ =
      customerId !== null && this.customerService.getProfileById
        ? this.customerService.getProfileById(customerId)
        : this.customerService.getOwnProfile(true);

    request$
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: (existing) => {
          this.profile.set(existing);
        },
        error: (err: unknown) => {
          if (customerId === null && err instanceof HttpErrorResponse && err.status === 404) {
            this.profile.set(null);
            return;
          }
          this.loadError.set('Unable to load customer profile.');
        },
      });
  }
}
