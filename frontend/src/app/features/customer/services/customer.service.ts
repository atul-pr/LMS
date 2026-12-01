import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../../environments/environment';
import { SKIP_ERROR_TOAST } from '../../../core/interceptors/error.interceptor';
import { PagedResponse } from '../../../shared/models/paged-response.model';
import {
  CreateCustomerProfileRequest,
  CustomerProfile,
  CustomersQuery,
} from '../models/customer.model';

@Injectable({ providedIn: 'root' })
export class CustomerService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = `${environment.apiUrl}/api/customers`;

  getOwnProfile(suppressNotFoundToast = true): Observable<CustomerProfile> {
    const context = suppressNotFoundToast
      ? new HttpContext().set(SKIP_ERROR_TOAST, true)
      : undefined;
    return this.http.get<CustomerProfile>(`${this.baseUrl}/me`, { context });
  }

  getProfileById(id: number): Observable<CustomerProfile> {
    return this.http.get<CustomerProfile>(`${this.baseUrl}/${id}`);
  }

  listCustomers(query: CustomersQuery = {}): Observable<PagedResponse<CustomerProfile>> {
    let params = new HttpParams()
      .set('page', String(query.page ?? 0))
      .set('size', String(query.size ?? 20));
    if (query.q && query.q.trim().length > 0) {
      params = params.set('q', query.q.trim());
    }
    if (query.kycStatus && query.kycStatus.trim().length > 0) {
      params = params.set('kycStatus', query.kycStatus.trim());
    }
    return this.http.get<PagedResponse<CustomerProfile>>(this.baseUrl, { params });
  }

  createProfile(payload: CreateCustomerProfileRequest): Observable<CustomerProfile> {
    return this.http.post<CustomerProfile>(this.baseUrl, payload);
  }
}
