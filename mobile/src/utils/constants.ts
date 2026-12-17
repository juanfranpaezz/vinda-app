// Expo SDK 55 inlines EXPO_PUBLIC_* at build time via Metro
// eslint-disable-next-line no-restricted-properties
const envApiUrl: string | undefined = process.env.EXPO_PUBLIC_API_URL || undefined;

const DEV_API_URL: string = envApiUrl ?? 'https://api.vinda.app';

// NOTE: service files (deviceTokenAPI, authAPI, etc.) already include /api/ in their paths.
// The base URL must NOT end with /api — otherwise routes double-prefix to /api/api/...
// F3-03 (2026-05-08): read EXPO_PUBLIC_API_URL in prod branch too.
// Previously hardcoded 'https://vinda.app' was safe because Caddy routes /api/* to backend,
// but the .env EXPO_PUBLIC_API_URL was being ignored — silent tech debt. Using envApiUrl
// honours a configured override (e.g. staging) without changing prod behaviour (same URL).
export const API_BASE_URL = __DEV__ ? DEV_API_URL : (envApiUrl ?? 'https://vinda.app');
export const WS_BASE_URL = __DEV__
  ? DEV_API_URL!.replace('http', 'ws') + '/ws'
  : 'wss://vinda.app/ws';

export const AUTH_TOKEN_KEY = 'vinda_auth_token';
export const REFRESH_TOKEN_KEY = 'vinda_refresh_token';
export const USER_DATA_KEY = 'vinda_user_data';
/** Expo Push Token stored for unregistration on logout */
export const PUSH_TOKEN_KEY = 'vinda_push_token';

/** Invitación amigos pendiente (post-login, igual que web). */
export const PENDING_FRIEND_INVITE_KEY = 'vinda_pending_friend_invite';

/** Last selected company/branch context for professional role. */
export const CURRENT_COMPANY_KEY = 'vinda_current_company';

/** Timestamp (ms) when the user dismissed the phone banner post-Google login. 7-day cooldown. */
export const PHONE_BANNER_DISMISSED_KEY = 'vinda_phone_banner_dismissed_at';

/**
 * WAVE-B7 fix CAT08-03 (audit 2026-04-25): Ley 25.326 Art 16.
 * ISO timestamp at which the requested account deletion will execute (now + 30d grace).
 * Set after successful POST /api/account/delete-request, cleared after cancel.
 * Drives the persistent "Tu cuenta se eliminará el ..." banner across app starts.
 */
export const ACCOUNT_DELETE_SCHEDULED_AT_KEY = 'vinda_account_delete_scheduled_at';

/**
 * OR-07 Ley 25.326 Art 5.2 — legal document versions.
 * Must stay in sync with:
 *   - TosAcceptanceFilter.CURRENT_TOS_VERSION (backend)
 *   - CURRENT_TOS_VERSION in frontend/src/pages/legal/TermsOfService.jsx
 * When bumped: both mobile + frontend must update in the same release.
 */
// HOTFIX-NEW-02 (2026-04-25): bumped CURRENT_PRIVACY_VERSION 1 -> 2 to match
// backend (TosAcceptanceFilter.CURRENT_PRIVACY_VERSION) and frontend (PrivacyPolicy.jsx).
// Without this bump, the mobile LegalReacceptModal label says "(v1)" while the user is
// actually consenting to v2 server-side — Ley 25.326 Art 5.2 informed-consent issue.
// CURRENT_TOS_VERSION stays at 1 (TermsOfService unchanged in B9).
export const CURRENT_TOS_VERSION = 1;
export const CURRENT_PRIVACY_VERSION = 2;

export const APPOINTMENT_STATUS = {
  PENDING: 'PENDING',
  CONFIRMED: 'CONFIRMED',
  CANCELLED: 'CANCELLED',
  COMPLETED: 'COMPLETED',
  NO_SHOW: 'NO_SHOW',
  PENDING_APPROVAL: 'PENDING_APPROVAL',
} as const;

/** Human-readable labels for appointment statuses — single source of truth. */
export const APPOINTMENT_STATUS_LABELS: Record<string, string> = {
  PENDING: 'Pendiente',
  PENDING_APPROVAL: 'Pend. aprobación',
  CONFIRMED: 'Confirmado',
  CANCELLED: 'Cancelado',
  COMPLETED: 'Realizado',
  NO_SHOW: 'No asistió',
};

export const PAYMENT_METHODS = [
  { value: 'CASH', label: 'Efectivo' },
  { value: 'CARD', label: 'Tarjeta' },
  { value: 'TRANSFER', label: 'Transferencia' },
  { value: 'MERCADO_PAGO', label: 'Mercado Pago' },
  { value: 'OTHER', label: 'Otro' },
] as const;

export const STALE_TIME = {
  appointments: 30 * 1000,
  profile: 5 * 60 * 1000,
  search: 60 * 1000,
} as const;
