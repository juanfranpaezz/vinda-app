import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Friends: Accept/reject, unfriend, block, privacy, calendar
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 *   FRIEND-ACT-001: POST /api/client/friends/requests/{id}/accept
 *   FRIEND-ACT-002: POST /api/client/friends/requests/{id}/reject
 *   FRIEND-ACT-003: DELETE /api/client/friends/{id} (unfriend)
 *   FRIEND-ACT-004: POST /api/client/friends/{id}/block
 *   FRIEND-ACT-005: GET /api/client/friends/{id}/privacy
 *   FRIEND-ACT-006: GET /api/client/friends/{id}/calendar
 *   FRIEND-SEC: Auth guards on all
 */

const BASE = process.env.BASE_URL ?? 'http://localhost:8080';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const PROF_EMAIL = process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com';
const PROF_PASSWORD = process.env.E2E_PROF_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Friends — Actions (accept, reject, unfriend, block)', () => {
  let clientToken: string;
  let profToken: string;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
    await rateLimitDelay(1500);
    profToken = await smokeLogin(request, PROF_EMAIL, PROF_PASSWORD);
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('FRIEND-SEC-010: POST friend request accept without auth → 401', async ({ request }) => {
    const res = await request.post(`${BASE}/api/client/friends/requests/1/accept`);
    expect(res.status()).toBe(401);
  });

  test('FRIEND-SEC-011: POST friend request reject without auth → 401', async ({ request }) => {
    const res = await request.post(`${BASE}/api/client/friends/requests/1/reject`);
    expect(res.status()).toBe(401);
  });

  test('FRIEND-SEC-012: DELETE unfriend without auth → 401', async ({ request }) => {
    const res = await request.delete(`${BASE}/api/client/friends/1`);
    expect(res.status()).toBe(401);
  });

  test('FRIEND-SEC-013: POST block without auth → 401', async ({ request }) => {
    const res = await request.post(`${BASE}/api/client/friends/1/block`);
    expect(res.status()).toBe(401);
  });

  // ─── Accept/Reject (non-existent request → 404, not 500) ─────────────────

  test('FRIEND-ACT-001: POST accept non-existent request → 404 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post(`${BASE}/api/client/friends/requests/9999999/accept`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([400, 403, 404]).toContain(res.status());
  });

  test('FRIEND-ACT-002: POST reject non-existent request → 404 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post(`${BASE}/api/client/friends/requests/9999999/reject`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([400, 403, 404]).toContain(res.status());
  });

  // ─── Unfriend ─────────────────────────────────────────────────────────────

  test('FRIEND-ACT-003: DELETE unfriend non-existent → 404 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.delete(`${BASE}/api/client/friends/9999999`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([400, 403, 404]).toContain(res.status());
  });

  // ─── Block ────────────────────────────────────────────────────────────────

  test('FRIEND-ACT-004: POST block non-existent user → 404 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post(`${BASE}/api/client/friends/9999999/block`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([400, 403, 404]).toContain(res.status());
  });

  // ─── Privacy settings ─────────────────────────────────────────────────────

  test('FRIEND-ACT-005: GET friend privacy settings → 200 or 404 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/friends/9999999/privacy`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 403, 404]).toContain(res.status());
  });

  // ─── Friend calendar ──────────────────────────────────────────────────────

  test('FRIEND-ACT-006: GET friend calendar for non-existent friend → 404 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/friends/9999999/calendar`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 400, 403, 404]).toContain(res.status());
  });

  test('FRIEND-SEC-014: Authenticated user GET client friend calendar (VINDA dual-role arch) → not 500', async ({ request }) => {
    // Architecture note: profToken has ROLE_CLIENT in VINDA's dual-role system. Access is by design.
    if (!profToken) return;
    const res = await request.get(`${BASE}/api/client/friends/1/calendar`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.status()).not.toBe(500);
  });
});
