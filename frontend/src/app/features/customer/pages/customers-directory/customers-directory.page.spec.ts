import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { PagedResponse } from '../../../../shared/models/paged-response.model';
import { CustomerProfile } from '../../models/customer.model';
import { CustomerService } from '../../services/customer.service';
import { CustomersDirectoryPageComponent } from './customers-directory.page';

describe('CustomersDirectoryPageComponent', () => {
  const sampleCustomer: CustomerProfile = {
    id: 11,
    userId: 101,
    fullName: 'Aarav Sharma',
    email: 'customer@truedue.test',
    phone: '+91-9876543210',
    nationalIdMasked: 'XXXX-XXXX-4321',
    dateOfBirth: '1994-06-15',
    monthlyIncome: 120000,
    creditScore: 760,
    kycStatus: 'VERIFIED',
    createdAt: '2026-12-01T00:00:00Z',
    updatedAt: '2026-12-01T00:00:00Z',
  };

  it('loads paginated customers and applies search and KYC filters', async () => {
    const paged: PagedResponse<CustomerProfile> = {
      content: [sampleCustomer],
      page: 0,
      size: 20,
      totalElements: 1,
      totalPages: 1,
      first: true,
      last: true,
    };
    const listCustomersSpy = vi.fn(() => of(paged));

    await TestBed.configureTestingModule({
      imports: [CustomersDirectoryPageComponent],
      providers: [
        provideRouter([]),
        {
          provide: CustomerService,
          useValue: {
            listCustomers: listCustomersSpy,
          },
        },
      ],
    }).compileComponents();

    const fixture = TestBed.createComponent(CustomersDirectoryPageComponent);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Aarav Sharma');
    expect(text).toContain('VERIFIED');
    expect(listCustomersSpy).toHaveBeenCalledWith({
      q: '',
      kycStatus: '',
      page: 0,
      size: 20,
    });

    const comp = fixture.componentInstance;
    comp['filterForm'].patchValue({ q: 'aarav', kycStatus: 'VERIFIED' });
    comp.applyFilters();

    expect(listCustomersSpy).toHaveBeenLastCalledWith({
      q: 'aarav',
      kycStatus: 'VERIFIED',
      page: 0,
      size: 20,
    });
  });
});
