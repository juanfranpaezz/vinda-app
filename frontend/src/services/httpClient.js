/**
 * Cliente HTTP centralizado para todos los servicios del frontend.
 *
 * Responsabilidades:
 * - Agrega el header Authorization (Bearer token) automáticamente.
 * - Maneja renovación de token (401 → refresh → reintento) de forma transparente.
 * - Maneja rate limit (429) con mensaje claro.
 * - Normaliza mensajes de error del backend (error, message, detail, title).
 * - Emite el evento 'vinda:session-expired' cuando la sesión no puede renovarse,
 *   permitiendo que AuthContext escuche y haga logout sin acoplamiento directo.
 *
 * Uso:
 *   import { httpClient } from '../httpClient';
 *   const data = await httpClient.get('/professional/appointments', { params: { ... } });
 */

import axios from 'axios';
// NEW-03 W-B10b: privacy-mode crash protection — JWT token reads/writes survive incognito.
// Silent storage failure on writes is acceptable here: incognito users get session-scoped auth
// (re-login required next session), which matches their privacy expectations.
import { safeGetItem, safeSetItem } from '../utils/safeLocalStorage';

const BASE_URL = import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080/api';

const httpClient = axios.create({
  baseURL: BASE_URL,
  headers: { 'Content-Type': 'application/json' },
  // Required for VSESSID cookie gate: browser must send HttpOnly cookies cross-origin.
  // CORS configuration on the backend already sets Access-Control-Allow-Credentials: true.
  withCredentials: true,
});

// ── Interceptor de REQUEST: inyecta el token JWT ──────────────────────────────

httpClient.interceptors.request.use(
  (config) => {
    const token = safeGetItem('vinda_token');
    if (token) {
      config.headers.Authorization = `Bearer ${token}`;
    } else {
      // No token in storage — remove any stale default header so public endpoints
      // do not receive an expired token that would trigger a 401 → session-expired flow.
      delete config.headers.Authorization;
      delete httpClient.defaults.headers.common.Authorization;
    }
    return config;
  },
  (error) => Promise.reject(error)
);

// ── Interceptor de RESPONSE: manejo de errores y refresh de token ─────────────

let isRefreshing = false;
let pendingRequests = [];

const drainPendingRequests = (newToken) => {
  pendingRequests.forEach((cb) => cb(newToken));
  pendingRequests = [];
};

const rejectPendingRequests = (error) => {
  pendingRequests.forEach((cb) => cb(null, error));
  pendingRequests = [];
};

const dispatchSessionExpired = () => {
  window.dispatchEvent(new CustomEvent('vinda:session-expired'));
};

/**
 * OR-07 Ley 25.326 Art 5.2: emit a DOM event so App.jsx (React) can show LegalReacceptModal.
 * Same pattern as vinda:session-expired — keeps httpClient free of React dependencies.
 * @param {function} resolver - Called by LegalReacceptModal after successful accept-legal POST.
 *   The resolver triggers a retry of the original blocked request.
 */
const dispatchLegalReacceptRequired = (resolver) => {
  window.dispatchEvent(new CustomEvent('vinda:legal-reaccept-required', { detail: { resolver } }));
};

const buildApiError = (axiosError) => {
  const data = axiosError.response?.data ?? {};
  const rawMessage =
    data.error || data.message || data.detail || data.title ||
    `Error ${axiosError.response?.status ?? 'desconocido'}`;

  // El backend a veces prefija el mensaje con "ClassName: mensaje util"
  const friendlyMessage = rawMessage.includes(':')
    ? rawMessage.split(':').slice(1).join(':').trim()
    : rawMessage;

  const error = new Error(friendlyMessage || rawMessage);
  error.status      = axiosError.response?.status;
  error.code        = data.code;
  error.data        = data;
  error.fieldErrors = (data.details && typeof data.details === 'object') ? data.details : null;
  // Preservar error.response para componentes que usan err.response?.data?.message (patrón axios nativo)
  error.response    = axiosError.response;
  return error;
};

httpClient.interceptors.response.use(
  (response) => response,
  async (error) => {
    const originalRequest = error.config;

    // ── 412 Precondition Failed: legal consent outdated or missing (OR-07) ──
    // TosAcceptanceFilter returns 412 + code LEGAL_REACCEPT_REQUIRED when the user's
    // acceptedTosVersion / acceptedPrivacyVersion is null or below CURRENT_TOS_VERSION.
    // We emit a DOM event so App.jsx (React) can show LegalReacceptModal.
    // Same decoupling pattern as vinda:session-expired — httpClient stays plain JS.
    if (
      error.response?.status === 412 &&
      error.response?.data?.code === 'LEGAL_REACCEPT_REQUIRED' &&
      !originalRequest._legalRetry
    ) {
      originalRequest._legalRetry = true; // Prevent infinite loop if accept-legal itself 412s
      return new Promise((resolve, reject) => {
        // Resolver: called by LegalReacceptModal after successful POST /auth/accept-legal
        dispatchLegalReacceptRequired(() => {
          httpClient(originalRequest).then(resolve).catch(reject);
        });
      });
    }

    // ── 429 Too Many Requests ──
    if (error.response?.status === 429) {
      const rateError = new Error(
        'Demasiadas solicitudes. Por favor, esperá un momento antes de intentar nuevamente.'
      );
      rateError.status = 429;
      rateError.isRateLimit = true;
      return Promise.reject(rateError);
    }

    // ── 401 Unauthorized: intentar renovar el token ──
    if (
      error.response?.status === 401 &&
      !originalRequest._retry &&
      !originalRequest.url?.includes('/auth/refresh') &&
      !originalRequest.url?.includes('/auth/login') &&
      !originalRequest.url?.includes('/auth/register')
    ) {
      if (isRefreshing) {
        // Otro request ya está refrescando: encolar y esperar el nuevo token
        return new Promise((resolve, reject) => {
          pendingRequests.push((newToken, err) => {
            if (err) return reject(err);
            originalRequest.headers.Authorization = `Bearer ${newToken}`;
            resolve(httpClient(originalRequest));
          });
        });
      }

      originalRequest._retry = true;
      isRefreshing = true;

      const refreshToken = safeGetItem('vinda_refresh_token');

      if (!refreshToken) {
        isRefreshing = false;
        dispatchSessionExpired();
        return Promise.reject(buildSessionExpiredError());
      }

      try {
        const refreshResponse = await axios.post(`${BASE_URL}/auth/refresh`, { refreshToken });
        const { token, refreshToken: newRefresh, userId, email, role, profileId } = refreshResponse.data;

        safeSetItem('vinda_token', token);
        if (newRefresh) safeSetItem('vinda_refresh_token', newRefresh);
        safeSetItem('vinda_user', JSON.stringify({
          id: userId,
          email,
          role: role || 'CLIENT',
          ClientId: profileId,
        }));

        httpClient.defaults.headers.common.Authorization = `Bearer ${token}`;
        drainPendingRequests(token);

        originalRequest.headers.Authorization = `Bearer ${token}`;
        return httpClient(originalRequest);
      } catch {
        rejectPendingRequests(buildSessionExpiredError());
        dispatchSessionExpired();
        return Promise.reject(buildSessionExpiredError());
      } finally {
        isRefreshing = false;
      }
    }

    // ── Resto de errores HTTP ──
    return Promise.reject(buildApiError(error));
  }
);

function buildSessionExpiredError() {
  const error = new Error('Sesión expirada. Por favor, iniciá sesión nuevamente.');
  error.isAuthError = true;
  error.shouldLogout = true;
  return error;
}

/**
 * Helpers que devuelven el body de la respuesta directamente (response.data).
 * Equivalentes al pattern `request()` que tenían los servicios fetch-based.
 *
 * Uso preferido para servicios nuevos y migraciones de `fetch`:
 *   const data = await api.get('/services');
 *   const created = await api.post('/services', payload);
 *
 * Para necesitar la respuesta HTTP completa (status, headers):
 *   const response = await httpClient.get('/path');
 *   const { data, status } = response;
 */
const api = {
  get:    (path, config)        => httpClient.get(path, config).then((r) => r.data),
  post:   (path, data, config)  => httpClient.post(path, data, config).then((r) => r.data),
  put:    (path, data, config)  => httpClient.put(path, data, config).then((r) => r.data),
  patch:  (path, data, config)  => httpClient.patch(path, data, config).then((r) => r.data),
  delete: (path, config)        => httpClient.delete(path, config).then((r) => r.data),
};

export { httpClient, api };
