/**
 * consumer-mock.ts
 *
 * Mock service for consumer D flows.
 * Real backend endpoints (C.1-C.7) require Backend Batch 2 completion
 * (~24-26 April 2026 per ROADMAP_V1_D). This mock unblocks mobile
 * scaffolding so screens can be built and styled in parallel.
 *
 * Replace each function body with real httpClient calls once
 * Worker-D (consumer-links) and Worker-E (OTP auth) complete.
 */

import type {
  ConsumerRegisterRequest,
  ConsumerOtpVerifyRequest,
  ConsumerAuthResponse,
  ConsumerResendOtpRequest,
  CompanyConsumerLinkDTO,
  UpdatePermissionsRequest,
  RevokeConsentRequest,
  BusinessByUsernameDTO,
} from '../../types/api';

// Simulated network delay to make mock feel realistic
const MOCK_DELAY_MS = 600;

function delay(ms: number): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

// ── Fixture data ─────────────────────────────────────────────────────────────

const MOCK_TOKEN = 'mock-consumer-jwt-token';
const MOCK_REFRESH_TOKEN = 'mock-consumer-refresh-token';

const MOCK_LINKS: CompanyConsumerLinkDTO[] = [
  {
    id: 1,
    companyId: 101,
    companyName: 'Pilates Flow',
    companyUsername: 'pilates-flow',
    companyCategory: 'Fitness & Wellness',
    permissions: {
      allowDirectBooking: true,
      allowAIPropose: true,
      allowCancel: true,
      allowReschedule: false,
      allowShareHistory: false,
      allowReminderSend: true,
      allowPaymentCollection: false,
    },
    isBlocked: false,
    firstContactAt: '2026-03-01T10:00:00',
    lastVisitAt: '2026-04-15T17:30:00',
    visitCount: 12,
    activeConsentVersion: 'v1.0',
    lastConsentGrantedAt: '2026-03-01T10:05:00',
    createdAt: '2026-03-01T10:00:00',
  },
  {
    id: 2,
    companyId: 102,
    companyName: 'Dra. López Nutrición',
    companyUsername: 'dra-lopez',
    companyCategory: 'Salud',
    permissions: {
      allowDirectBooking: false,
      allowAIPropose: false,
      allowCancel: false,
      allowReschedule: false,
      allowShareHistory: false,
      allowReminderSend: true,
      allowPaymentCollection: false,
    },
    isBlocked: false,
    firstContactAt: '2026-02-10T09:00:00',
    lastVisitAt: '2026-04-10T09:00:00',
    visitCount: 6,
    activeConsentVersion: 'v1.0',
    lastConsentGrantedAt: '2026-02-10T09:10:00',
    createdAt: '2026-02-10T09:00:00',
  },
  {
    id: 3,
    companyId: 103,
    companyName: 'Estilo María',
    companyUsername: 'estilo-maria',
    companyCategory: 'Belleza',
    permissions: {
      allowDirectBooking: true,
      allowAIPropose: true,
      allowCancel: true,
      allowReschedule: true,
      allowShareHistory: false,
      allowReminderSend: true,
      allowPaymentCollection: false,
    },
    isBlocked: false,
    firstContactAt: '2026-01-20T14:00:00',
    lastVisitAt: '2026-04-01T16:00:00',
    visitCount: 8,
    activeConsentVersion: 'v1.0',
    lastConsentGrantedAt: '2026-01-20T14:10:00',
    createdAt: '2026-01-20T14:00:00',
  },
];

// Mutable local state so toggle actions persist during the session
let mockLinks: CompanyConsumerLinkDTO[] = MOCK_LINKS.map((l) => ({ ...l, permissions: { ...l.permissions } }));

// ── Auth endpoints ────────────────────────────────────────────────────────────

/**
 * Step 1 of consumer onboarding: register phone + name.
 * Backend will send OTP to phone via WA (or Twilio fallback).
 * POST /api/consumer/register (Worker-E, Batch 2)
 */
export async function consumerRegister(
  request: ConsumerRegisterRequest
): Promise<{ message: string }> {
  await delay(MOCK_DELAY_MS);
  // Validate format mock-side for realistic error feedback
  if (!request.phone || request.phone.length < 8) {
    throw new Error('Teléfono inválido');
  }
  return { message: 'OTP enviado por WhatsApp' };
}

/**
 * Step 2: verify OTP code received on phone.
 * Returns JWT on success.
 * POST /api/consumer/verify-otp (Worker-E, Batch 2)
 */
export async function consumerVerifyOtp(
  request: ConsumerOtpVerifyRequest
): Promise<ConsumerAuthResponse> {
  await delay(MOCK_DELAY_MS);
  // Mock: any 6-digit code passes; 000000 simulates wrong code
  if (request.code === '000000') {
    throw new Error('Código incorrecto. Intentá de nuevo.');
  }
  if (request.code.length !== 6) {
    throw new Error('El código debe tener 6 dígitos');
  }
  return {
    token: MOCK_TOKEN,
    refreshToken: MOCK_REFRESH_TOKEN,
    userId: 9001,
    phone: request.phone,
    fullName: 'Carla Prueba',
    accountStatus: 'ACTIVE',
  };
}

/**
 * Resend OTP to the given phone.
 * POST /api/consumer/resend-otp (Worker-E, Batch 2)
 */
export async function consumerResendOtp(
  request: ConsumerResendOtpRequest
): Promise<{ message: string }> {
  await delay(MOCK_DELAY_MS);
  return { message: 'Nuevo código enviado' };
}

// ── Consumer links endpoints (C.1-C.7) ───────────────────────────────────────

/**
 * List all business links for the authenticated consumer.
 * GET /api/consumer/links (Worker-D, Batch 2)
 */
export async function getConsumerLinks(): Promise<CompanyConsumerLinkDTO[]> {
  await delay(MOCK_DELAY_MS);
  return mockLinks;
}

/**
 * Get permissions for a specific linked business.
 * GET /api/consumer/links/{linkId} (Worker-D, Batch 2)
 */
export async function getConsumerLink(linkId: number): Promise<CompanyConsumerLinkDTO> {
  await delay(MOCK_DELAY_MS);
  const link = mockLinks.find((l) => l.id === linkId);
  if (!link) throw new Error('Negocio no encontrado');
  return link;
}

/**
 * Update permission toggles for a linked business.
 * PATCH /api/consumer/links/{linkId}/permissions (Worker-D, Batch 2)
 */
export async function updateConsumerPermissions(
  linkId: number,
  permissions: UpdatePermissionsRequest
): Promise<CompanyConsumerLinkDTO> {
  await delay(MOCK_DELAY_MS);
  const idx = mockLinks.findIndex((l) => l.id === linkId);
  if (idx === -1) throw new Error('Negocio no encontrado');
  mockLinks[idx] = {
    ...mockLinks[idx],
    permissions: { ...mockLinks[idx].permissions, ...permissions },
  };
  return mockLinks[idx];
}

/**
 * Revoke (unlink) a business — creates ConsentRecord with action=REVOKE.
 * DELETE /api/consumer/links/{linkId} (Worker-D, Batch 2)
 */
export async function revokeConsumerLink(
  linkId: number,
  _request?: RevokeConsentRequest
): Promise<void> {
  await delay(MOCK_DELAY_MS);
  mockLinks = mockLinks.filter((l) => l.id !== linkId);
}

/**
 * Resolve a business by @username (deep-link entry point).
 * GET /api/public/businesses/@{username} (Worker-F, Batch 2)
 */
export async function getBusinessByUsername(
  username: string
): Promise<BusinessByUsernameDTO> {
  await delay(MOCK_DELAY_MS);
  // Find in existing mock links for consistency
  const existing = MOCK_LINKS.find((l) => l.companyUsername === username);
  if (existing) {
    return {
      companyId: existing.companyId,
      username: existing.companyUsername ?? username,
      name: existing.companyName,
      category: existing.companyCategory,
      defaultPermissions: {
        allowDirectBooking: true,
        allowAIPropose: true,
        allowCancel: true,
        allowReschedule: true,
        allowReminderSend: true,
      },
    };
  }
  throw new Error(`Negocio @${username} no encontrado en la red VINDA`);
}

/**
 * Grant consent to a business found via deep-link.
 * Creates CompanyConsumerLink + ConsentRecord.
 * POST /api/consumer/links (Worker-D, Batch 2)
 */
export async function grantConsent(
  companyId: number,
  permissions: UpdatePermissionsRequest
): Promise<CompanyConsumerLinkDTO> {
  await delay(MOCK_DELAY_MS);
  const now = new Date().toISOString();
  const newLink: CompanyConsumerLinkDTO = {
    id: Date.now(),
    companyId,
    companyName: `Negocio #${companyId}`,
    permissions: {
      allowDirectBooking: permissions.allowDirectBooking ?? true,
      allowAIPropose: permissions.allowAIPropose ?? true,
      allowCancel: permissions.allowCancel ?? true,
      allowReschedule: permissions.allowReschedule ?? true,
      allowShareHistory: false, // Always default false — Ley 25.326 opt-out
      allowReminderSend: permissions.allowReminderSend ?? true,
      allowPaymentCollection: false,
    },
    isBlocked: false,
    visitCount: 0,
    activeConsentVersion: 'v1.0',
    lastConsentGrantedAt: now,
    createdAt: now,
  };
  mockLinks = [...mockLinks, newLink];
  return newLink;
}
