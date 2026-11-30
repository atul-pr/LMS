import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../../environments/environment';
import {
  CreateLoanProductRequest,
  LoanProduct,
  UpdateProductRateRequest,
} from '../models/loan-product.model';

@Injectable({ providedIn: 'root' })
export class LoanProductService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = `${environment.apiUrl}/api/loan-products`;

  listActiveProducts(): Observable<LoanProduct[]> {
    return this.http.get<LoanProduct[]>(this.baseUrl);
  }

  listAllProducts(): Observable<LoanProduct[]> {
    return this.http.get<LoanProduct[]>(`${this.baseUrl}/all`);
  }

  getProduct(id: number): Observable<LoanProduct> {
    return this.http.get<LoanProduct>(`${this.baseUrl}/${id}`);
  }

  createProduct(payload: CreateLoanProductRequest): Observable<LoanProduct> {
    return this.http.post<LoanProduct>(this.baseUrl, payload);
  }

  updateProductRates(id: number, payload: UpdateProductRateRequest): Observable<LoanProduct> {
    return this.http.patch<LoanProduct>(`${this.baseUrl}/${id}/rates`, payload);
  }
}
