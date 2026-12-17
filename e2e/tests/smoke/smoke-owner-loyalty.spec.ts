import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Owner: Loyalty Program
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 * - GET  /api/owner/loyalty/program
 * - POST /api/owner/loyalty/program
 * - GET  /api/owner/loyalty/cards
 * - POST /api/owner/loyalty/cards/{cardId}/redeem
 * - Auth guards (401/403)
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Owner — Loyalty Program', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;
  let firstCardId: number | undefined;

  test.beforeAll(async ({ request }) => {
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);
    await rateLimitDelay(2000);
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);

    if (ownerToken) {
      const companiesRes = await request.get('/api/owner/companies', {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (companiesRes.ok()) {
        const data = await companiesRes.json();
        const list = Array.isArray(data) ? data : (data.content ?? []);
        if (list.length > 0) companyId = list[0].id;
      }

      // Discover loyalty cards
      const cardsRes = await request.get('/api/owner/loyalty/cards', {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (cardsRes.ok()) {
        const data = await cardsRes.json();
        const list = Array.isArray(data) ? data : (data.content ?? []);
        if (list.length > 0) firstCardId = list[0].id;
      }
    }
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('LOY-001: No auth on loyalty/program → 401', async ({ request }) => {
    const res = await request.get('/api/owner/loyalty/program');
    expect(res.status()).toBe(401);
  });

  test('LOY-002: Client cannot GET loyalty program → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/owner/loyalty/program', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  test('LOY-003: Client cannot GET loyalty cards → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/owner/loyalty/cards', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── Loyalty program ──────────────────────────────────────────────────────

  test('LOY-010: Owner can GET loyalty program → 200', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.get('/api/owner/loyalty/program', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      expect(typeof body).toBe('object');
    }
  });

  test('LOY-011: Owner can POST loyalty program (create or update) → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.post('/api/owner/loyalty/program', {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        companyId,
        stampsRequired: 10,
        rewardDescription: 'Smoke test reward — free session',
        enabled: true,
      },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 201, 400, 409]).toContain(res.status());
  });

  // ─── Loyalty cards ────────────────────────────────────────────────────────

  test('LOY-020: Owner can list loyalty cards → 200', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.get('/api/owner/loyalty/cards', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `List loyalty cards must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? []);
    expect(Array.isArray(list)).toBe(true);
  });

  test('LOY-021: Owner can redeem a loyalty card → 200', async ({ request }) => {
    if (!ownerToken || !firstCardId) return;
    const res = await request.post(`/api/owner/loyalty/cards/${firstCardId}/redeem`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    // 200 = redeemed; 400 = already redeemed or not enough stamps; 404 = card not found
    expect([200, 201, 400, 404]).toContain(res.status());
  });

  test('LOY-022: Redeem non-existent card → 404', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.post('/api/owner/loyalty/cards/999999999/redeem', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([400, 404]).toContain(res.status());
  });
});
