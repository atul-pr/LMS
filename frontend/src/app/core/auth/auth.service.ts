import { HttpClient } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { Observable, catchError, finalize, map, of, shareReplay, tap, throwError } from 'rxjs';
import { environment } from '../../../environments/environment';
import { AuthResponse, LoginRequest, RegisterRequest, RoleName, UserProfile } from './auth.models';
import { TokenStorageService } from './token-storage.service';

/**
 * Manages TrueDue JWT authentication state, token refresh, and current user signal.
 */
@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly tokenStorage = inject(TokenStorageService);
  private readonly router = inject(Router);
  private readonly authBaseUrl = `${environment.apiUrl}/api/auth`;

  private readonly currentUserState = signal<UserProfile | null>(null);
  private refreshInFlight$: Observable<AuthResponse> | null = null;

  readonly currentUser = this.currentUserState.asReadonly();
  readonly isAuthenticated = computed(() => this.currentUserState() !== null);

  login(credentials: LoginRequest): Observable<AuthResponse> {
    return this.http
      .post<AuthResponse>(`${this.authBaseUrl}/login`, credentials)
      .pipe(tap((response) => this.applyAuthResponse(response)));
  }

  register(payload: RegisterRequest): Observable<AuthResponse> {
    return this.http
      .post<AuthResponse>(`${this.authBaseUrl}/register`, payload)
      .pipe(tap((response) => this.applyAuthResponse(response)));
  }

  refresh(): Observable<AuthResponse> {
    if (this.refreshInFlight$) {
      return this.refreshInFlight$;
    }

    const refreshToken = this.tokenStorage.getRefreshToken();
    if (!refreshToken) {
      return throwError(() => new Error('No refresh token available'));
    }

    // Coalesce concurrent 401 refresh requests so token rotation only runs once.
    this.refreshInFlight$ = this.http
      .post<AuthResponse>(`${this.authBaseUrl}/refresh`, { refreshToken })
      .pipe(
        tap((response) => this.applyAuthResponse(response)),
        finalize(() => {
          this.refreshInFlight$ = null;
        }),
        shareReplay(1)
      );

    return this.refreshInFlight$;
  }

  logout(): Observable<void> {
    const refreshToken = this.tokenStorage.getRefreshToken();
    const revoke$ = refreshToken
      ? this.http.post<void>(`${this.authBaseUrl}/logout`, { refreshToken }).pipe(
          catchError(() => of(void 0))
        )
      : of(void 0);

    return revoke$.pipe(
      tap(() => this.clearSessionAndRedirect()),
      map(() => void 0)
    );
  }

  loadCurrentUser(): Observable<UserProfile | null> {
    if (!this.tokenStorage.getAccessToken()) {
      this.currentUserState.set(null);
      return of(null);
    }

    return this.http.get<UserProfile>(`${this.authBaseUrl}/me`).pipe(
      tap((user) => this.currentUserState.set(user)),
      catchError(() => {
        this.tokenStorage.clear();
        this.currentUserState.set(null);
        return of(null);
      })
    );
  }

  clearSessionAndRedirect(): void {
    this.tokenStorage.clear();
    this.currentUserState.set(null);
    void this.router.navigate(['/auth/login']);
  }

  hasAnyRole(allowedRoles: readonly RoleName[]): boolean {
    const user = this.currentUserState();
    if (!user) {
      return false;
    }
    return allowedRoles.some((role) => user.roles.includes(role));
  }

  homeRouteForCurrentUser(): string {
    const roles = this.currentUserState()?.roles ?? [];
    return this.homeRouteForRoles(roles);
  }

  homeRouteForRoles(roles: readonly RoleName[]): string {
    if (roles.includes('ADMIN')) {
      return '/home/admin';
    }
    if (roles.includes('APPROVER')) {
      return '/home/approver';
    }
    if (roles.includes('LOAN_OFFICER')) {
      return '/home/officer';
    }
    if (roles.includes('CUSTOMER')) {
      return '/home/customer';
    }
    return '/auth/login';
  }

  private applyAuthResponse(response: AuthResponse): void {
    this.tokenStorage.saveTokens(response.accessToken, response.refreshToken);
    this.currentUserState.set(response.user);
  }
}
