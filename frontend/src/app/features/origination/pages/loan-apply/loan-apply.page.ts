import { DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { ActivatedRoute, Router } from '@angular/router';
import { Observable, finalize, switchMap } from 'rxjs';
import { LoanApplication } from '../../models/loan-application.model';
import { LoanProduct } from '../../models/loan-product.model';
import { LoanApplicationService } from '../../services/loan-application.service';
import { LoanProductService } from '../../services/loan-product.service';

@Component({
  selector: 'app-loan-apply-page',
  imports: [
    DecimalPipe,
    ReactiveFormsModule,
    MatCardModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatButtonModule,
    MatProgressSpinnerModule,
  ],
  templateUrl: './loan-apply.page.html',
  styleUrl: './loan-apply.page.scss',
})
export class LoanApplyPageComponent implements OnInit {
  private readonly fb = inject(FormBuilder);
  private readonly productService = inject(LoanProductService);
  private readonly applicationService = inject(LoanApplicationService);
  private readonly snackBar = inject(MatSnackBar);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  protected readonly products = signal<LoanProduct[]>([]);
  protected readonly selectedProductId = signal<number | null>(null);
  protected readonly selectedProduct = computed(
    () => this.products().find((p) => p.id === this.selectedProductId()) ?? null
  );
  protected readonly loadingInitial = signal(true);
  protected readonly saving = signal(false);
  protected readonly draftId = signal<number | null>(null);
  private draftVersion: number | null = null;

  protected readonly form = this.fb.group({
    productId: [null as number | null, Validators.required],
    requestedAmount: [null as number | null, [Validators.required, Validators.min(0.01)]],
    tenureMonths: [null as number | null, [Validators.required, Validators.min(1), Validators.pattern(/^\d+$/)]],
    purpose: ['', [Validators.required, Validators.maxLength(255)]],
  });

  ngOnInit(): void {
    this.form.controls.productId.valueChanges.subscribe((productId) => {
      this.selectedProductId.set(productId);
      this.applyProductValidators(productId);
    });

    this.productService
      .listActiveProducts()
      .pipe(finalize(() => this.loadingInitial.set(false)))
      .subscribe((products) => {
        this.products.set(products);
        const queryId = this.route.snapshot.queryParamMap.get('id');
        if (queryId && !Number.isNaN(Number(queryId))) {
          this.loadExistingDraft(Number(queryId));
        } else if (products.length === 1) {
          this.form.controls.productId.setValue(products[0].id);
        }
      });
  }

  saveDraft(): void {
    if (!this.validateBeforeAction()) {
      return;
    }

    this.saving.set(true);
    this.persistDraft()
      .pipe(finalize(() => this.saving.set(false)))
      .subscribe((saved) => {
        this.applySavedState(saved);
        this.snackBar.open(`Draft ${saved.applicationNumber} saved.`, 'Dismiss', { duration: 4000 });
      });
  }

  submitApplication(): void {
    if (!this.validateBeforeAction()) {
      return;
    }

    this.saving.set(true);
    const id = this.draftId();
    const submit$: Observable<LoanApplication> =
      id !== null && this.form.pristine
        ? this.applicationService.submit(id)
        : this.persistDraft().pipe(switchMap((saved) => this.applicationService.submit(saved.id)));

    submit$
      .pipe(finalize(() => this.saving.set(false)))
      .subscribe((submitted) => {
        this.snackBar.open(`Application ${submitted.applicationNumber} submitted.`, 'Dismiss', {
          duration: 4000,
        });
        void this.router.navigate(['/origination/applications']);
      });
  }

  private loadExistingDraft(id: number): void {
    this.applicationService.getById(id).subscribe((app) => {
      if (app.status !== 'DRAFT') {
        void this.router.navigate(['/origination/applications']);
        return;
      }
      this.draftId.set(app.id);
      this.draftVersion = app.version;
      this.form.patchValue({
        productId: app.productId,
        requestedAmount: app.requestedAmount,
        tenureMonths: app.tenureMonths,
        purpose: app.purpose,
      });
      this.selectedProductId.set(app.productId);
      this.applyProductValidators(app.productId);
      this.form.markAsPristine();
    });
  }

  private applyProductValidators(productId: number | null): void {
    const product = this.products().find((p) => p.id === productId);
    const amountControl = this.form.controls.requestedAmount;
    const tenureControl = this.form.controls.tenureMonths;

    if (product) {
      amountControl.setValidators([
        Validators.required,
        Validators.min(product.minAmount),
        Validators.max(product.maxAmount),
      ]);
      tenureControl.setValidators([
        Validators.required,
        Validators.min(product.minTenureMonths),
        Validators.max(product.maxTenureMonths),
        Validators.pattern(/^\d+$/),
      ]);
    } else {
      amountControl.setValidators([Validators.required, Validators.min(0.01)]);
      tenureControl.setValidators([Validators.required, Validators.min(1), Validators.pattern(/^\d+$/)]);
    }

    amountControl.updateValueAndValidity({ emitEvent: false });
    tenureControl.updateValueAndValidity({ emitEvent: false });
  }

  private validateBeforeAction(): boolean {
    if (this.saving()) {
      return false;
    }
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return false;
    }
    return true;
  }

  private persistDraft(): Observable<LoanApplication> {
    const raw = this.form.getRawValue();
    const payload = {
      productId: raw.productId!,
      requestedAmount: Number(raw.requestedAmount!),
      tenureMonths: Number(raw.tenureMonths!),
      purpose: (raw.purpose ?? '').trim(),
    };

    const existingId = this.draftId();
    if (existingId === null) {
      return this.applicationService.createDraft(payload);
    }
    return this.applicationService.updateDraft(existingId, {
      ...payload,
      version: this.draftVersion,
    });
  }

  private applySavedState(saved: LoanApplication): void {
    this.draftId.set(saved.id);
    this.draftVersion = saved.version;
    this.form.markAsPristine();
  }
}
