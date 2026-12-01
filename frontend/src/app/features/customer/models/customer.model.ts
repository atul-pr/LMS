export type KycStatus = 'PENDING' | 'VERIFIED' | 'REJECTED';

export interface CustomerProfile {
  id: number;
  userId: number;
  fullName: string;
  email: string;
  phone: string;
  nationalIdMasked: string;
  dateOfBirth: string;
  monthlyIncome: number;
  creditScore: number | null;
  kycStatus: KycStatus;
  createdAt: string;
  updatedAt: string;
}

export interface CreateCustomerProfileRequest {
  fullName: string;
  email: string;
  phone: string;
  nationalIdMasked: string;
  dateOfBirth: string;
  monthlyIncome: number;
}

export interface CustomersQuery {
  q?: string;
  kycStatus?: KycStatus | '';
  page?: number;
  size?: number;
}
