import { HttpClient, HttpContext } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../../environments/environment';
import { SKIP_ERROR_TOAST } from '../../../core/interceptors/error.interceptor';
import { CreateCustomerProfileRequest, CustomerProfile } from '../models/customer.model';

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

  createProfile(payload: CreateCustomerProfileRequest): Observable<CustomerProfile> {
    return this.http.post<CustomerProfile>(this.baseUrl, payload);
  }
}
