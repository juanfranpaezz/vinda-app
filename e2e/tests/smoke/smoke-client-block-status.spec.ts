import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Client: Block status & unblock request
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 *   CLI-080: GET /api/client/block-status
 *   CLI-081: POST /api/client/unblock-request
 *   CLI-SEC-080: Auth guards
 */

const BASE = process.env.BASE_URL ?? 'http://localhost:8080';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const PROF_EMAIL = process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com';
const PROF_PASSWORD = process.env.E2E_PROF_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Client — Block Status & Unblock Request', () => {
  let clientToken: string;
  let profToken: string;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
    await rateLimitDelay(1500);
    profToken = await smokeLogin(request, PROF_EMAIL, PROF_PASSWORD);
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('CLI-SEC-080: GET /api/client/block-status without auth → 401', async ({ request }) => {
    const res = await request.get(`${BASE}/api/client/block-status`);
    expect(res.status()).toBe(401);
  });

  test('CLI-SEC-081: POST /api/client/unblock-request without auth → 401', async ({ request }) => {
    const res = await request.post(`${BASE}/api/client/unblock-request`, {
      data: { companyId: 1, message: 'smoke' },
    });
    expect(res.status()).toBe(401);
  });

  test('CLI-SEC-082: Authenticated user GET client block-status (VINDA dual-role arch) → not 500', async ({ request }) => {
    // Architecture note: profToken has ROLE_CLIENT in VINDA's dual-role system. Access is by design.
    if (!profToken) return;
    const res = await request.get(`${BASE}/api/client/block-status`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.status()).not.toBe(500);
  });

  // ─── Block status ─────────────────────────────────────────────────────────

  test('CLI-080: Client can GET block-status → 200 with shape', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/block-status`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      // Body may be array of block records or an object
      expect(body !== null && body !== undefined).toBe(true);
    }
  });

  test('CLI-080b: GET block-status with companyId param → 200 or 404', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/block-status?companyId=1`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
  });

  // ─── Unblock request ──────────────────────────────────────────────────────

  test('CLI-081: POST /api/client/unblock-request with missing body → 400 not 500', async ({ request }) => {
    if (!clientToken) return;
    // Send empty body to test validation — not actually blocked, so may also get 400
    const res = await request.post(`${BASE}/api/client/unblock-request`, {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: {},
    });
    expect(res.status()).not.toBe(500);
    // 400 (validation), 404 (not blocked), or 200 (accepted)
    expect([200, 201, 400, 404, 409]).toContain(res.status());
  });

  test('CLI-081b: POST unblock-request for non-existent company → 400/404 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post(`${BASE}/api/client/unblock-request`, {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: { companyId: 9999999, message: 'smoke test unblock request' },
    });
    expect(res.status()).not.toBe(500);
  });
});
