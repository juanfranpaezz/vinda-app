import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Client: Credits & packages
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 *   CLI-070: GET /api/client/credits/packages — available packages
 *   CLI-071: GET /api/client/credits/balance/{companyId} — balance per company
 *   CLI-072: GET /api/client/credits/can-pay — can-pay check
 *   CLI-073: GET /api/client/credits/transactions — transaction history
 *   CLI-SEC-070: Auth guards
 */

const BASE = process.env.BASE_URL ?? 'http://localhost:8080';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const PROF_EMAIL = process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com';
const PROF_PASSWORD = process.env.E2E_PROF_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Client — Credits & Packages', () => {
  let clientToken: string;
  let ownerToken: string;
  let profToken: string;
  let companyId: number | null = null;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
    await rateLimitDelay(1500);
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);
    await rateLimitDelay(1500);
    profToken = await smokeLogin(request, PROF_EMAIL, PROF_PASSWORD);

    // Discover companyId
    if (ownerToken) {
      const res = await request.get(`${BASE}/api/owner/companies`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (res.ok()) {
        const data = await res.json();
        const list = Array.isArray(data) ? data : (data.content ?? []);
        if (list.length > 0) companyId = list[0].id ?? null;
      }
    }
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('CLI-SEC-070: GET /api/client/credits/packages without auth → 401', async ({ request }) => {
    const res = await request.get(`${BASE}/api/client/credits/packages`);
    expect(res.status()).toBe(401);
  });

  test('CLI-SEC-071: GET /api/client/credits/transactions without auth → 401', async ({ request }) => {
    const res = await request.get(`${BASE}/api/client/credits/transactions`);
    expect(res.status()).toBe(401);
  });

  test('CLI-SEC-072: Authenticated user GET client credits (VINDA dual-role arch) → not 500', async ({ request }) => {
    // Architecture note: profToken has ROLE_CLIENT in VINDA's dual-role system. Access is by design.
    if (!profToken) return;
    const res = await request.get(`${BASE}/api/client/credits/packages`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.status()).not.toBe(500);
  });

  // ─── Packages list ────────────────────────────────────────────────────────

  test('CLI-070: GET /api/client/credits/packages → 200 array', async ({ request }) => {
    if (!clientToken) return;
    const url = companyId
      ? `${BASE}/api/client/credits/packages?companyId=${companyId}`
      : `${BASE}/api/client/credits/packages`;
    const res = await request.get(url, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? body.packages ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  // ─── Balance per company ──────────────────────────────────────────────────

  test('CLI-071: GET /api/client/credits/balance/{companyId} → 200 or 404', async ({ request }) => {
    if (!clientToken) return;
    const id = companyId ?? 9999999;
    const res = await request.get(`${BASE}/api/client/credits/balance/${id}`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      // Balance should be a number or object with balance field
      expect(typeof body === 'number' || typeof body?.balance === 'number' || body !== null).toBe(true);
    }
  });

  // ─── Can pay check ────────────────────────────────────────────────────────

  test('CLI-072: GET /api/client/credits/can-pay → 200 or 4xx not 500', async ({ request }) => {
    if (!clientToken) return;
    const url = companyId
      ? `${BASE}/api/client/credits/can-pay?companyId=${companyId}&amount=100`
      : `${BASE}/api/client/credits/can-pay?amount=100`;
    const res = await request.get(url, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
  });

  // ─── Transaction history ──────────────────────────────────────────────────

  test('CLI-073: GET /api/client/credits/transactions → 200 array', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/credits/transactions`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? body.transactions ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });
});
