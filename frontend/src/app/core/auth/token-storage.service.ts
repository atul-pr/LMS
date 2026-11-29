import { Injectable } from '@angular/core';

const ACCESS_TOKEN_KEY = 'truedue_access_token';
const REFRESH_TOKEN_KEY = 'truedue_refresh_token';

/**
 * Persists JWT access and refresh tokens in sessionStorage when running in a browser.
 */
@Injectable({ providedIn: 'root' })
export class TokenStorageService {
  getAccessToken(): string | null {
    return this.readItem(ACCESS_TOKEN_KEY);
  }

  getRefreshToken(): string | null {
    return this.readItem(REFRESH_TOKEN_KEY);
  }

  saveTokens(accessToken: string, refreshToken: string): void {
    this.writeItem(ACCESS_TOKEN_KEY, accessToken);
    this.writeItem(REFRESH_TOKEN_KEY, refreshToken);
  }

  clear(): void {
    if (typeof sessionStorage === 'undefined') {
      return;
    }
    sessionStorage.removeItem(ACCESS_TOKEN_KEY);
    sessionStorage.removeItem(REFRESH_TOKEN_KEY);
  }

  private readItem(key: string): string | null {
    if (typeof sessionStorage === 'undefined') {
      return null;
    }
    return sessionStorage.getItem(key);
  }

  private writeItem(key: string, value: string): void {
    if (typeof sessionStorage === 'undefined') {
      return;
    }
    sessionStorage.setItem(key, value);
  }
}
