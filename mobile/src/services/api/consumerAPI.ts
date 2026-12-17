/**
 * consumerAPI.ts
 *
 * Real HTTP implementations for all consumer-D endpoints.
 * Replaces consumer-mock.ts — all functions keep the same TypeScript signatures
 * so screens can be updated with a one-line import change.
 *
 * Auth model:
 *   - /api/auth/consumer-register + /api/auth/consumer-verify-otp: NO auth header.
 *     These are public onboarding endpoints; sending a stale CLIENT/PROFESSIONAL token
 *     would cause 401 or incorrect identity on the server side.
 *   - /api/consumer/links* endpoints: CONSUMER JWT required.
 *     After verifyOtp the caller stores the token via setAuthToken() + secureStorage.
 *     The shared httpClient interceptor then attaches it automatically.
 *   - /api/public/businesses/*: public, no auth.
 */

import axios from 'axios';
import { httpClient } from './httpClient';
import { API_BASE_URL } from '../../utils/constants';
import type {
  ConsumerRegisterRequest,
  ConsumerOtpVerifyRequest,
  ConsumerAuthResponse,
  CompanyConsumerLinkDTO,
  UpdatePermissionsRequest,
  BusinessByUsernameDTO,
} from '../../types/api';

// ── Public axios instance (no token interceptor) ─────────────────────────────
// Consumer auth endpoints must NOT carry the main app JWT: a logged-in
// CLIENT/PROFESSIONAL token would be sent otherwise, causing 401 on consumer routes.
const publicClient = axios.create({
  baseURL: API_BASE_URL,
  timeout: 15000,
  headers: { 'Content-Type': 'application/json' },
});

// ── Auth endpoints (no token required) ───────────────────────────────────────

/**
 * Step 1 of consumer onboarding: register phone + name.
 * Backend sends OTP to phone via WhatsApp (or Twilio fallback).
 * POST /api/auth/consumer-register  (corrected from mock comment /api/consumer/register)
 *
 * No auth header: this is the account-creation entry point for unauthenticated users.
 */
export async function consumerRegister(
  request: ConsumerRegisterRequest
): Promise<{ message: string }> {
  // Uses publicClient — see module-level comment on auth model
  const res = await publicClient.post<{ message: string; otpSentChannel?: string }>(
    '/api/auth/consumer-register',
    {
      email: request.email,
      phone: request.phone,
      fullName: request.fullName,
    }
  );
  // Normalize to { message } shape the screen expects
  return { message: res.data.message ?? 'OTP enviado' };
}

/**
 * Step 2: verify OTP code received on phone.
 * Returns JWT (token + refreshToken) on success.
 * POST /api/auth/consumer-verify-otp
 *
 * No auth header: pre-authentication step; caller stores the returned token.
 * Field name: backend DTO expects `otpCode`, NOT `code` (aligned with frontend consumerAuthAPI.js).
 */
export async function consumerVerifyOtp(
  request: ConsumerOtpVerifyRequest
): Promise<ConsumerAuthResponse> {
  // Uses publicClient — caller must store token via setAuthToken() after success
  const res = await publicClient.post<ConsumerAuthResponse>(
    '/api/auth/consumer-verify-otp',
    {
      phone: request.phone,
      // Backend DTO field is `otpCode` (see frontend/src/api/consumerAuthAPI.js:verifyOtp)
      otpCode: request.code,
    }
  );
  return res.data;
}

/**
 * Resend OTP — no backend endpoint exists as of Batch 3+4.
 * Returns a user-visible error message so the screen can display it inline.
 * Implemented as a graceful no-op instead of a 404 call.
 */
export async function consumerResendOtp(
  _request: { phone: string }
): Promise<{ message: string }> {
  // No backend endpoint for resend-otp — display informative message to user
  throw new Error('El reenvío de código no está disponible por el momento. Intentá registrarte nuevamente.');
}

// ── Consumer links endpoints (CONSUMER JWT required) ─────────────────────────
// httpClient interceptor attaches the token stored in SecureStore automatically.
// Token is set by verify-otp caller via setAuthToken() before these calls run.

/**
 * List all business links for the authenticated consumer.
 * GET /api/consumer/links
 */
export async function getConsumerLinks(): Promise<CompanyConsumerLinkDTO[]> {
  // httpClient attaches CONSUMER JWT — set after successful verify-otp
  const res = await httpClient.get<CompanyConsumerLinkDTO[]>('/api/consumer/links');
  return res.data;
}

/**
 * Get a single linked business by link ID.
 * GET /api/consumer/links/{linkId}
 */
export async function getConsumerLink(linkId: number): Promise<CompanyConsumerLinkDTO> {
  const res = await httpClient.get<CompanyConsumerLinkDTO>(`/api/consumer/links/${linkId}`);
  return res.data;
}

/**
 * Update permission toggles for a linked business.
 * PUT /api/consumer/links/{linkId}/permissions
 * (Corrected from mock: PATCH → PUT per frontend consumerLinksAPI.js)
 */
export async function updateConsumerPermissions(
  linkId: number,
  permissions: UpdatePermissionsRequest
): Promise<CompanyConsumerLinkDTO> {
  const res = await httpClient.put<CompanyConsumerLinkDTO>(
    `/api/consumer/links/${linkId}/permissions`,
    permissions
  );
  return res.data;
}

/**
 * Revoke (soft-delete) a consumer link — creates ConsentRecord(action=REVOKE) on backend.
 * DELETE /api/consumer/links/{linkId}
 */
export async function revokeConsumerLink(
  linkId: number,
  // reason kept in signature for API parity with mock; backend currently ignores body on DELETE
  _request?: { reason?: string }
): Promise<void> {
  await httpClient.delete(`/api/consumer/links/${linkId}`);
}

/**
 * Resolve a business by username slug (deep-link entry point).
 * GET /api/public/businesses/by-username/{slug}  (corrected from mock: @{username} → by-username/{slug})
 * Public endpoint — uses publicClient (no auth required, no token leakage risk).
 */
export async function getBusinessByUsername(
  username: string
): Promise<BusinessByUsernameDTO> {
  // publicClient: discovery endpoint is unauthenticated — no consumer JWT needed
  const res = await publicClient.get<BusinessByUsernameDTO>(
    `/api/public/businesses/by-username/${encodeURIComponent(username)}`
  );
  return res.data;
}

/**
 * WAVE-B7 fix CAT08-09 (audit 2026-04-25).
 * Mirror of backend ConsentRecordDTO — minimum surface needed by mobile UI.
 * (Backend dto in com.vinda.vinda.model.dto.consumer.ConsentRecordDTO.)
 */
export interface ConsentRecordDTO {
  id: number;
  linkId: number;
  /** GRANT | REVOKE | MODIFY (mirrors backend ConsentAction enum) */
  action: string;
  /** Permission key affected, e.g. "allowDirectBooking" — null when action covers all */
  permissionType?: string | null;
  /** New boolean value after the change (null for REVOKE all) */
  newValue?: boolean | null;
  /** WHATSAPP | EMAIL | IN_APP | DEEP_LINK */
  channel?: string | null;
  consentVersion?: string | null;
  recordedAt: string;
}

/**
 * Get full consent history for a linked business (Ley 25.326 Art 14 — derecho de acceso).
 * GET /api/consumer/links/{linkId}/consents
 *
 * Returns chronological list (backend orders by recordedAt DESC).
 * Backend enforces @consentSecurity.isOwnLink(linkId, auth) — IDOR-safe.
 */
export async function getConsentHistory(linkId: number): Promise<ConsentRecordDTO[]> {
  const res = await httpClient.get<ConsentRecordDTO[]>(`/api/consumer/links/${linkId}/consents`);
  return res.data;
}

/**
 * Grant consent to a business found via deep-link.
 * Creates a ConsentRecord on an existing CompanyConsumerLink.
 * POST /api/consumer/links/{linkId}/consents
 *
 * Caller flow (business/[username].tsx):
 *   1. getBusinessByUsername(username) → BusinessByUsernameDTO with companyId
 *   2. grantConsent(companyId, permissions) — this function
 *
 * The backend is expected to find-or-create the CompanyConsumerLink by companyId
 * and return the full link DTO after recording the consent.
 *
 * Fallback: if backend returns a link ID in the consent record, we fetch the full
 * link DTO with getConsumerLink(). If the backend returns the full DTO directly
 * (preferred), we use that.
 */
export async function grantConsent(
  companyId: number,
  permissions: UpdatePermissionsRequest
): Promise<CompanyConsumerLinkDTO> {
  // POST to consents endpoint with companyId — backend creates link if not exists
  // linkId is unknown at this point; backend resolves by companyId in the body
  const res = await httpClient.post<CompanyConsumerLinkDTO | { linkId: number }>(
    `/api/consumer/links/consents`,
    {
      companyId,
      permissions,
    }
  );

  // If backend returns a full CompanyConsumerLinkDTO, use it directly
  if ('id' in res.data) {
    return res.data as CompanyConsumerLinkDTO;
  }

  // If backend returns { linkId }, fetch the full DTO
  const linkId = (res.data as { linkId: number }).linkId;
  return getConsumerLink(linkId);
}
