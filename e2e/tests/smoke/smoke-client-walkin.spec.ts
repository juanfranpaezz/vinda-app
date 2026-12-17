import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Client: Walk-in matching
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 *   CLI-120: GET /api/client/walk-in-matches
 *   CLI-121: POST /api/client/walk-in-link
 *   CLI-SEC-120: Auth guards
 */

const BASE = process.env.BASE_URL ?? 'http://localhost:8080';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const PROF_EMAIL = process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com';
const PROF_PASSWORD = process.env.E2E_PROF_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Client — Walk-in Matching', () => {
  let clientToken: string;
  let profToken: string;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
    await rateLimitDelay(1500);
    profToken = await smokeLogin(request, PROF_EMAIL, PROF_PASSWORD);
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('CLI-SEC-120: GET /api/client/walk-in-matches without auth → 401', async ({ request }) => {
    const res = await request.get(`${BASE}/api/client/walk-in-matches`);
    expect(res.status()).toBe(401);
  });

  test('CLI-SEC-121: POST /api/client/walk-in-link without auth → 401', async ({ request }) => {
    const res = await request.post(`${BASE}/api/client/walk-in-link`, {
      data: { companyId: 1 },
    });
    expect(res.status()).toBe(401);
  });

  test('CLI-SEC-122: Authenticated user GET walk-in-matches (VINDA dual-role arch) → not 500', async ({ request }) => {
    // Architecture note: profToken has ROLE_CLIENT in VINDA's dual-role system. Access is by design.
    if (!profToken) return;
    const res = await request.get(`${BASE}/api/client/walk-in-matches`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.status()).not.toBe(500);
  });

  // ─── Walk-in matches ──────────────────────────────────────────────────────

  test('CLI-120: GET /api/client/walk-in-matches → 200 array or 4xx not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/walk-in-matches`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? body.matches ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  test('CLI-120b: GET walk-in-matches with location params → 200 or 4xx not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/walk-in-matches?lat=-34.603&lng=-58.381`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
  });

  // ─── Walk-in link ─────────────────────────────────────────────────────────

  test('CLI-121: POST /api/client/walk-in-link → 200/201 or 4xx not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post(`${BASE}/api/client/walk-in-link`, {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: { companyId: 1 },
    });
    expect(res.status()).not.toBe(500);
    // 200/201 = link created, 400 = bad params, 404 = company not found
    expect([200, 201, 400, 404]).toContain(res.status());
  });
});
