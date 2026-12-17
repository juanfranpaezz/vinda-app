/**
 * saasAPI.js — VINDA SaaS billing API client
 *
 * Calls /api/saas/subscription/* endpoints (SaasSubscriptionController.java).
 * Separate from ownerBillingAPI (company subscription display) and
 * from /api/integrations/mercadopago (marketplace payments to clients).
 *
 * Feature flag note: auto-charge is disabled by default (vinda.billing.auto-charge.enabled=false).
 * Card capture still works — tokens are stored and charged when CEO flips the flag (D2 2026-04-19).
 *
 * Security: companyId is NOT sent in any request — the backend resolves it from the
 * authenticated JWT. Sending companyId from the client was an IDOR vector (BV3-001/002, R-04).
 *
 * HTTP client: uses the shared httpClient (VITE_API_BASE_URL env var) so production builds
 * point to the real API server, not localhost. Token injection and error normalization
 * are handled centrally by the httpClient interceptors.
 */
import { api } from '../services/httpClient';

/**
 * Initiates an MP card capture session for the authenticated owner's company.
 * Returns { cardSessionUrl: string } — the MP page where the owner enters their card.
 * If the backend returns { error: "capture_disabled" } it means the MP credentials
 * are not yet configured — UI should show the "available soon" message instead of redirecting.
 *
 * POST /api/saas/subscription/card-session
 * No body needed — backend resolves companyId from JWT (IDOR fix BV3-001).
 */
export const createCardSession = async () => {
  // httpClient interceptors add Bearer token and normalize errors to Spanish
  return api.post('/saas/subscription/card-session');
};

/**
 * Persists the MP card token after the owner returns from the MP card capture page.
 * MP redirects back with ?mp_token=X in the query string — that value goes here.
 *
 * POST /api/saas/subscription/card-callback?mpToken=X
 * No companyId param — backend resolves it from JWT (IDOR fix BV3-002).
 * Returns { message: string, cardBrand?: string, cardLastFour?: string }
 */
export const handleCardCallback = async (mpToken) => {
  const params = new URLSearchParams({ mpToken });
  // httpClient interceptors add Bearer token and normalize errors to Spanish
  return api.post(`/saas/subscription/card-callback?${params}`);
};

const saasAPI = { createCardSession, handleCardCallback };
export default saasAPI;
