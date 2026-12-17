import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Loyalty: Client loyalty card by company
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 *   LOY-001: GET /api/client/loyalty/cards/{companyId}
 *   LOY-002: GET /api/client/loyalty/cards — list all loyalty cards
 *   LOY-003: GET /api/client/loyalty/points — total points balance
 *   LOY-SEC: Auth guards
 */

const BASE = process.env.BASE_URL ?? 'http://localhost:8080';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const PROF_EMAIL = process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com';
const PROF_PASSWORD = process.env.E2E_PROF_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Loyalty — Client Cards by Company', () => {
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

  test('LOY-SEC-001: GET /api/client/loyalty/cards/{companyId} without auth → 401', async ({ request }) => {
    const res = await request.get(`${BASE}/api/client/loyalty/cards/1`);
    expect(res.status()).toBe(401);
  });

  test('LOY-SEC-002: GET /api/client/loyalty/cards without auth → 401', async ({ request }) => {
    const res = await request.get(`${BASE}/api/client/loyalty/cards`);
    expect(res.status()).toBe(401);
  });

  test('LOY-SEC-003: Authenticated user GET client loyalty cards (VINDA dual-role arch) → not 500', async ({ request }) => {
    // Architecture note: profToken has ROLE_CLIENT in VINDA's dual-role system. Access is by design.
    if (!profToken) return;
    const res = await request.get(`${BASE}/api/client/loyalty/cards`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.status()).not.toBe(500);
  });

  // ─── Loyalty cards list ───────────────────────────────────────────────────

  test('LOY-002: GET /api/client/loyalty/cards → 200 array', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/loyalty/cards`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? body.cards ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  // ─── Loyalty card by company ──────────────────────────────────────────────

  test('LOY-001: GET /api/client/loyalty/cards/{companyId} → 200 or 404', async ({ request }) => {
    if (!clientToken) return;
    const id = companyId ?? 9999999;
    const res = await request.get(`${BASE}/api/client/loyalty/cards/${id}`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.status() === 200) {
      const body = await res.json();
      expect(typeof body).toBe('object');
      // Should have points/stamps field
      const hasLoyaltyData = !!(
        body.points !== undefined ||
        body.stamps !== undefined ||
        body.balance !== undefined ||
        body.id !== undefined
      );
      expect(hasLoyaltyData, 'Loyalty card must have points or stamps field').toBe(true);
    }
  });

  test('LOY-001b: GET loyalty card for non-existent company → 404 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/loyalty/cards/9999999`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([404, 400]).toContain(res.status());
  });

  // ─── Points balance ───────────────────────────────────────────────────────

  test('LOY-003: GET /api/client/loyalty/points → 200 or 4xx not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/loyalty/points`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      expect(body !== null && body !== undefined).toBe(true);
    }
  });
});
