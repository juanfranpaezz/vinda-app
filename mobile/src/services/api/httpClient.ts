import axios, { AxiosError, InternalAxiosRequestConfig } from 'axios';
import { API_BASE_URL } from '../../utils/constants';
import { secureStorage } from '../storage/secureStorage';

// In-memory token cache: avoids SecureStore I/O on every request
let cachedToken: string | null = null;

/**
 * Call from AuthContext on login/logout/token refresh to keep the in-memory
 * cache in sync with SecureStore. This eliminates the async SecureStore read
 * from the hot path of every API request.
 */
export function setAuthToken(token: string | null): void {
  cachedToken = token;
}

/**
 * Forced-logout callback: set by AuthContext to avoid circular imports.
 * Called when a token refresh fails and the user must be redirected to login.
 */
let onForcedLogout: (() => void) | null = null;

export function registerForcedLogoutHandler(handler: () => void): void {
  onForcedLogout = handler;
}

export function unregisterForcedLogoutHandler(): void {
  onForcedLogout = null;
}

/**
 * OR-07 Ley 25.326 Art 5.2: callback registered by the app shell (_layout.tsx) so
 * httpClient can trigger the LegalReacceptModal without importing React or navigation.
 * Same decoupling pattern as onForcedLogout — avoids circular imports.
 *
 * The callback receives a resolver function; calling resolver() retries the original request.
 */
type LegalReacceptHandler = (resolver: () => void) => void;
let onLegalReacceptRequired: LegalReacceptHandler | null = null;

export function registerLegalReacceptHandler(handler: LegalReacceptHandler): void {
  onLegalReacceptRequired = handler;
}

export function unregisterLegalReacceptHandler(): void {
  onLegalReacceptRequired = null;
}

let isRefreshing = false;
let failedQueue: Array<{
  resolve: (token: string) => void;
  reject: (error: unknown) => void;
}> = [];

const processQueue = (error: unknown, token: string | null = null) => {
  failedQueue.forEach((prom) => {
    if (error) {
      prom.reject(error);
    } else {
      prom.resolve(token!);
    }
  });
  failedQueue = [];
};

export const httpClient = axios.create({
  baseURL: API_BASE_URL,
  timeout: 15000,
  headers: {
    'Content-Type': 'application/json',
  },
});

httpClient.interceptors.request.use(
  async (config: InternalAxiosRequestConfig) => {
    // Use in-memory cache first; fall back to SecureStore only if cache is cold
    const token = cachedToken ?? (await secureStorage.getToken());
    if (token && config.headers) {
      config.headers.Authorization = `Bearer ${token}`;
    }
    return config;
  },
  (error) => Promise.reject(error),
);

httpClient.interceptors.response.use(
  (response) => response,
  async (error: AxiosError) => {
    const originalRequest = error.config as InternalAxiosRequestConfig & {
      _retry?: boolean;
      _legalRetry?: boolean;
    };

    // ── 412 Precondition Failed: legal consent outdated or missing (OR-07) ──────
    // TosAcceptanceFilter returns 412 + code LEGAL_REACCEPT_REQUIRED when the
    // user's acceptedTosVersion / acceptedPrivacyVersion is null or below current.
    // We call the registered handler (set by _layout.tsx) to show LegalReacceptModal,
    // then retry the original request once the user accepts.
    // _legalRetry guard prevents infinite loop if /auth/accept-legal itself 412s (shouldn't happen
    // because TosAcceptanceFilter exempts /api/auth/**, but defensive coding here).
    if (
      error.response?.status === 412 &&
      (error.response?.data as { code?: string } | undefined)?.code === 'LEGAL_REACCEPT_REQUIRED' &&
      !originalRequest._legalRetry
    ) {
      originalRequest._legalRetry = true;

      if (!onLegalReacceptRequired) {
        // Handler not yet registered (e.g. app shell hasn't mounted) — propagate error
        return Promise.reject(error);
      }

      return new Promise((resolve, reject) => {
        // Resolver: called by LegalReacceptModal after successful POST /api/auth/accept-legal.
        // Retries the original blocked request with the same config.
        onLegalReacceptRequired!(() => {
          httpClient(originalRequest).then(resolve).catch(reject);
        });
      });
    }

    if (error.response?.status === 401 && !originalRequest._retry) {
      if (isRefreshing) {
        return new Promise((resolve, reject) => {
          failedQueue.push({
            resolve: (token: string) => {
              if (originalRequest.headers) {
                originalRequest.headers.Authorization = `Bearer ${token}`;
              }
              resolve(httpClient(originalRequest));
            },
            reject,
          });
        });
      }

      originalRequest._retry = true;
      isRefreshing = true;

      try {
        const refreshToken = await secureStorage.getRefreshToken();
        if (!refreshToken) {
          throw new Error('No refresh token');
        }

        const { data } = await httpClient.post('/api/auth/refresh', {
          refreshToken,
        });

        // Store both tokens atomically and update in-memory cache
        await Promise.all([
          secureStorage.setToken(data.token),
          secureStorage.setRefreshToken(data.refreshToken),
        ]);
        cachedToken = data.token;

        processQueue(null, data.token);

        if (originalRequest.headers) {
          originalRequest.headers.Authorization = `Bearer ${data.token}`;
        }
        return httpClient(originalRequest);
      } catch (refreshError) {
        processQueue(refreshError, null);
        cachedToken = null;
        await secureStorage.clearAll();
        // Trigger navigation to login — handler is injected by AuthContext to avoid circular import
        onForcedLogout?.();
        throw refreshError;
      } finally {
        isRefreshing = false;
      }
    }

    return Promise.reject(error);
  },
);
