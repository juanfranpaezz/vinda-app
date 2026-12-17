/**
 * API client for Google Calendar OAuth2 integration.
 *
 * All endpoints require authentication (PROFESSIONAL or OWNER role) except /available.
 * companyId is required — a professional may belong to multiple companies,
 * so the token is scoped per company (multi-tenant requirement).
 *
 * Backend: GET /api/gcal/available (public), GET /api/gcal/connect,
 *          DELETE /api/gcal/disconnect, GET /api/gcal/status
 */
import { api } from '../httpClient';

/**
 * Checks if Google OAuth2 credentials are configured server-side.
 * Public endpoint — no authentication required.
 * Returns { available: boolean } — false when GOOGLE_CLIENT_ID env var is absent or set to "TBD".
 *
 * R-41: frontend uses this to hide the GCal integration card when creds are not set up.
 * When the env var is eventually set in prod, the card reappears automatically.
 */
export const getGCalAvailability = () =>
  api.get('/gcal/available');

/**
 * Fetches the Google OAuth2 consent URL and redirects the user.
 * The backend returns { authUrl: "..." } — we navigate there directly.
 * After OAuth, Google redirects to the backend callback, which then
 * redirects to /settings/integrations?gcal=success|error.
 *
 * @param {number} companyId - current company context for the professional
 */
export const initiateGCalConnect = async (companyId) => {
  const data = await api.get('/gcal/connect', { params: { companyId } });
  if (data?.authUrl) {
    // Full navigation required — OAuth flow must run in the top-level window
    window.location.href = data.authUrl;
  } else {
    throw new Error('No se pudo obtener la URL de autorización de Google');
  }
};

/**
 * Returns the current Google Calendar connection status for the authenticated professional.
 *
 * @param {number} companyId
 * @returns {{ connected: boolean, scope: string|null, lastSyncAt: string|null, expiresAt: string|null }}
 */
export const getGCalStatus = (companyId) =>
  api.get('/gcal/status', { params: { companyId } });

/**
 * Revokes the Google OAuth2 token and removes the integration.
 * Idempotent — safe to call even when not connected.
 *
 * @param {number} companyId
 */
export const disconnectGCal = (companyId) =>
  api.delete('/gcal/disconnect', { params: { companyId } });

export default {
  getGCalAvailability,
  initiateGCalConnect,
  getGCalStatus,
  disconnectGCal,
};
