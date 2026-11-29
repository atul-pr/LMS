import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../../environments/environment';
import { LoanProduct } from '../models/loan-product.model';

@Injectable({ providedIn: 'root' })
export class LoanProductService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = `${environment.apiUrl}/api/loan-products`;

  listActiveProducts(): Observable<LoanProduct[]> {
    return this.http.get<LoanProduct[]>(this.baseUrl);
  }

  getProduct(id: number): Observable<LoanProduct> {
    return this.http.get<LoanProduct>(`${this.baseUrl}/${id}`);
  }
}
