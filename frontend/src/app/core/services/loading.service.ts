import { HttpContextToken } from '@angular/common/http';
import { Injectable, computed, signal } from '@angular/core';

/**
 * Set on an HttpRequest context to bypass the global loading bar for background calls.
 */
export const SKIP_GLOBAL_LOADING = new HttpContextToken<boolean>(() => false);

/**
 * Tracks active HTTP requests across the application using signal state.
 */
@Injectable({ providedIn: 'root' })
export class LoadingService {
  private readonly activeRequests = signal(0);

  readonly activeCount = this.activeRequests.asReadonly();
  readonly isLoading = computed(() => this.activeRequests() > 0);

  start(): void {
    this.activeRequests.update((count) => count + 1);
  }

  stop(): void {
    this.activeRequests.update((count) => Math.max(0, count - 1));
  }

  reset(): void {
    this.activeRequests.set(0);
  }
}
