export type RoleName = 'CUSTOMER' | 'LOAN_OFFICER' | 'APPROVER' | 'ADMIN';

export interface LoginRequest {
  email: string;
  password: string;
}

export interface RegisterRequest {
  fullName: string;
  email: string;
  password: string;
}

export interface UserProfile {
  id: number;
  email: string;
  fullName: string;
  status: string;
  roles: RoleName[];
  createdAt: string;
}

export interface AuthResponse {
  tokenType: string;
  accessToken: string;
  accessTokenExpiresAt: string;
  refreshToken: string;
  refreshTokenExpiresAt: string;
  user: UserProfile;
}

export interface ApiErrorResponse {
  timestamp?: string;
  status?: number;
  error?: string;
  code?: string;
  message?: string;
  path?: string;
  fieldErrors?: Record<string, string>;
}
