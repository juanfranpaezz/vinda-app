/**
 * Consumer (Option D) helpers — analogous to helpers/auth.ts for existing roles.
 *
 * All functions in this file target endpoints from D_IMPLEMENTATION_PLAN_2026-04-19
 * Batch 2 (C.1–C.7). They will throw at runtime until Batch 2 is deployed to backend.
 *
 * // D Batch 2 dependency: Consumer endpoints C.1-C.7 are pending Worker-D/E/F.
 * // Unblock when: STATE.md shows "D Batch 2 DONE" and backend ships
 * // /api/consumer/*, /api/auth/consumer-register, /api/auth/consumer-verify-otp.
 */
import type { APIRequestContext } from '@playwright/test';

export const API_BASE = process.env.E2E_API_URL ?? 'http://127.0.0.1:8080/api';

export interface ConsumerRegisterStartDTO {
  otpSentChannel: 'WHATSAPP' | 'SMS';
  expiresInSeconds: number;
}

export interface ConsumerVerifyOtpResponse {
  token: string;
  refreshToken?: string;
  userId: number;
  email: string;
  role: string;
}

export interface ConsumerLinkDTO {
  linkId: number;
  companyId: number;
  companyName: string;
  companyUsername: string;
  allowDirectBooking: boolean;
  allowAIPropose: boolean;
  allowCancel: boolean;
  allowReschedule: boolean;
  allowShareHistory: boolean;
  allowReminderSend: boolean;
  allowPaymentCollection: boolean;
  visitCount: number;
  isBlocked: boolean;
}

/**
 * Step 1 of D-SEC-5 OTP flow: register consumer, receive OTP channel info.
 * Corresponds to POST /api/auth/consumer-register (C.6).
 */
export async function consumerRegisterStart(
  request: APIRequestContext,
  email: string,
  phone: string,
  fullName: string
): Promise<ConsumerRegisterStartDTO> {
  const res = await request.post(`${API_BASE}/auth/consumer-register`, {
    data: { email, phone, fullName },
  });
  if (![200, 201].includes(res.status())) {
    throw new Error(
      `consumer-register expected 200/201, got ${res.status()}: ${await res.text()}`
    );
  }
  return res.json();
}

/**
 * Step 2 of D-SEC-5 OTP flow: verify OTP and receive JWT.
 * Corresponds to POST /api/auth/consumer-verify-otp (C.7).
 */
export async function consumerVerifyOtp(
  request: APIRequestContext,
  phone: string,
  otpCode: string
): Promise<ConsumerVerifyOtpResponse> {
  const res = await request.post(`${API_BASE}/auth/consumer-verify-otp`, {
    data: { phone, otpCode },
  });
  if (!res.ok()) {
    throw new Error(
      `consumer-verify-otp expected 2xx, got ${res.status()}: ${await res.text()}`
    );
  }
  return res.json();
}

/**
 * List the calling consumer's own business links.
 * Corresponds to GET /api/consumer/links (C.1.a).
 */
export async function getConsumerLinks(
  request: APIRequestContext,
  token: string
): Promise<ConsumerLinkDTO[]> {
  const res = await request.get(`${API_BASE}/consumer/links`, {
    headers: { Authorization: `Bearer ${token}` },
  });
  if (!res.ok()) {
    throw new Error(
      `GET /consumer/links expected 2xx, got ${res.status()}: ${await res.text()}`
    );
  }
  return res.json();
}

/**
 * Update permission toggles on a consumer-business link.
 * Corresponds to PUT /api/consumer/links/{linkId}/permissions (C.2.a).
 */
export async function updateConsumerLinkPermissions(
  request: APIRequestContext,
  token: string,
  linkId: number,
  permissions: Partial<{
    allowDirectBooking: boolean;
    allowAIPropose: boolean;
    allowCancel: boolean;
    allowReschedule: boolean;
    allowShareHistory: boolean;
    allowReminderSend: boolean;
    allowPaymentCollection: boolean;
  }>
): Promise<ConsumerLinkDTO> {
  const res = await request.put(`${API_BASE}/consumer/links/${linkId}/permissions`, {
    headers: { Authorization: `Bearer ${token}` },
    data: permissions,
  });
  if (!res.ok()) {
    throw new Error(
      `PUT /consumer/links/${linkId}/permissions expected 2xx, got ${res.status()}: ${await res.text()}`
    );
  }
  return res.json();
}

/**
 * Revoke (soft-delete) a consumer-business link.
 * Corresponds to DELETE /api/consumer/links/{linkId} (C.2.b).
 * Backend soft-deletes: sets isBlocked=true + blockedReason="self-revoked"
 * and inserts a ConsentRecord with action=REVOKE.
 */
export async function revokeConsumerLink(
  request: APIRequestContext,
  token: string,
  linkId: number
): Promise<void> {
  const res = await request.delete(`${API_BASE}/consumer/links/${linkId}`, {
    headers: { Authorization: `Bearer ${token}` },
  });
  if (res.status() !== 204) {
    throw new Error(
      `DELETE /consumer/links/${linkId} expected 204, got ${res.status()}: ${await res.text()}`
    );
  }
}

/**
 * Resolve a business by @username (public, no auth required).
 * Corresponds to GET /api/public/businesses/by-username/{slug} (C.4).
 *
 * NOTE: The actual backend path is /by-username/{slug}, NOT /@{username}.
 * PublicBusinessResolverController strips leading @ server-side, so we can
 * pass with or without it — but the path segment is /by-username/.
 * See PublicBusinessResolverController.java @GetMapping("/by-username/{slug}").
 */
export async function resolveBusinessByUsername(
  request: APIRequestContext,
  username: string
): Promise<{ id: number; name: string; username: string } | null> {
  const res = await request.get(`${API_BASE}/public/businesses/by-username/${username}`);
  if (res.status() === 404) return null;
  if (!res.ok()) {
    throw new Error(
      `GET /public/businesses/@${username} expected 2xx/404, got ${res.status()}: ${await res.text()}`
    );
  }
  return res.json();
}
