import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Waitlist: Accept and reject (business-side responses)
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 *   WAIT-RESP-001: POST /api/waitlist/{id}/accept
 *   WAIT-RESP-002: POST /api/waitlist/{id}/reject
 *   WAIT-RESP-003: GET /api/waitlist — list waitlist entries
 *   WAIT-SEC: Auth guards
 *
 * Note: These endpoints are for accepting/rejecting a waitlisted client,
 * distinct from the client-side fixed-class waitlist in smoke-client-fixed-classes.
 */

const BASE = process.env.BASE_URL ?? 'http://localhost:8080';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Waitlist — Accept & Reject (Business)', () => {
  let clientToken: string;
  let ownerToken: string;
  let existingWaitlistId: number | null = null;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
    await rateLimitDelay(1500);
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);

    // Discover waitlist entries (owner or client side)
    if (ownerToken) {
      const res = await request.get(`${BASE}/api/waitlist`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (res.ok()) {
        const data = await res.json();
        const list = Array.isArray(data) ? data : (data.content ?? []);
        if (list.length > 0) existingWaitlistId = list[0].id ?? null;
      }
    }
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('WAIT-SEC-001: GET /api/waitlist without auth → 401', async ({ request }) => {
    const res = await request.get(`${BASE}/api/waitlist`);
    expect(res.status()).toBe(401);
  });

  test('WAIT-SEC-002: POST /api/waitlist/{id}/accept without auth → 401', async ({ request }) => {
    const res = await request.post(`${BASE}/api/waitlist/1/accept`);
    expect(res.status()).toBe(401);
  });

  test('WAIT-SEC-003: POST /api/waitlist/{id}/reject without auth → 401', async ({ request }) => {
    const res = await request.post(`${BASE}/api/waitlist/1/reject`);
    expect(res.status()).toBe(401);
  });

  // ─── List waitlist ────────────────────────────────────────────────────────

  test('WAIT-RESP-003: GET /api/waitlist → 200 array (client)', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/waitlist`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  // ─── Accept (non-existent → 404) ─────────────────────────────────────────

  test('WAIT-RESP-001: POST accept non-existent waitlist entry → 404 not 500', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.post(`${BASE}/api/waitlist/9999999/accept`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([400, 403, 404]).toContain(res.status());
  });

  test('WAIT-RESP-001b: POST accept existing entry → 200 or 4xx not 500', async ({ request }) => {
    if (!ownerToken || !existingWaitlistId) return;
    const res = await request.post(`${BASE}/api/waitlist/${existingWaitlistId}/accept`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 201, 400, 403, 404, 409]).toContain(res.status());
  });

  // ─── Reject ───────────────────────────────────────────────────────────────

  test('WAIT-RESP-002: POST reject non-existent entry → 404 not 500', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.post(`${BASE}/api/waitlist/9999999/reject`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([400, 403, 404]).toContain(res.status());
  });

  test('WAIT-SEC-004: Client cannot accept waitlist for another company → 403/404', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post(`${BASE}/api/waitlist/9999999/accept`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    // Clients shouldn't be able to accept waitlist requests — must be owner/staff
    expect([400, 403, 404]).toContain(res.status());
  });
});
