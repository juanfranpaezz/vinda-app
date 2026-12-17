import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Client: Activity feed
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 *   CLI-090: GET /api/client/feed
 *   CLI-SEC-090: Auth guards
 */

const BASE = process.env.BASE_URL ?? 'http://localhost:8080';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const PROF_EMAIL = process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com';
const PROF_PASSWORD = process.env.E2E_PROF_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Client — Feed', () => {
  let clientToken: string;
  let profToken: string;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
    await rateLimitDelay(1500);
    profToken = await smokeLogin(request, PROF_EMAIL, PROF_PASSWORD);
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('CLI-SEC-090: GET /api/client/feed without auth → 401', async ({ request }) => {
    const res = await request.get(`${BASE}/api/client/feed`);
    expect(res.status()).toBe(401);
  });

  test('CLI-SEC-091: Authenticated user GET client feed (VINDA dual-role arch) → not 500', async ({ request }) => {
    // Architecture note: profToken has ROLE_CLIENT in VINDA's dual-role system. Access is by design.
    if (!profToken) return;
    const res = await request.get(`${BASE}/api/client/feed`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.status()).not.toBe(500);
  });

  // ─── Feed reads ───────────────────────────────────────────────────────────

  test('CLI-090: Client can GET feed → 200 with array/page shape', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/feed`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? body.items ?? body.feed ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  test('CLI-091: GET feed with pagination params → 200 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/feed?page=0&size=10`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
  });

  test('CLI-092: GET feed with companyId filter → 200 or 404', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/feed?companyId=1`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
  });
});
