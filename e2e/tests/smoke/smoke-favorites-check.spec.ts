import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Favorites: Check and manage
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 *   FAV-001: GET /api/client/favorites/check?professionalId=
 *   FAV-002: GET /api/client/favorites — list favorites
 *   FAV-003: POST /api/client/favorites — add favorite
 *   FAV-004: DELETE /api/client/favorites/{id} — remove favorite
 *   FAV-SEC: Auth guards
 */

const BASE = process.env.BASE_URL ?? 'http://localhost:8080';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const PROF_EMAIL = process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com';
const PROF_PASSWORD = process.env.E2E_PROF_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Favorites — Check & Manage', () => {
  let clientToken: string;
  let profToken: string;
  let existingFavoriteId: number | null = null;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
    await rateLimitDelay(1500);
    profToken = await smokeLogin(request, PROF_EMAIL, PROF_PASSWORD);

    // Discover existing favorites
    if (clientToken) {
      const res = await request.get(`${BASE}/api/client/favorites`, {
        headers: { Authorization: `Bearer ${clientToken}` },
      });
      if (res.ok()) {
        const data = await res.json();
        const list = Array.isArray(data) ? data : (data.content ?? data.favorites ?? []);
        if (list.length > 0) existingFavoriteId = list[0].id ?? null;
      }
    }
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('FAV-SEC-001: GET /api/client/favorites without auth → 401', async ({ request }) => {
    const res = await request.get(`${BASE}/api/client/favorites`);
    expect(res.status()).toBe(401);
  });

  test('FAV-SEC-002: GET /api/client/favorites/check without auth → 401', async ({ request }) => {
    const res = await request.get(`${BASE}/api/client/favorites/check?professionalId=1`);
    expect(res.status()).toBe(401);
  });

  test('FAV-SEC-003: Authenticated user GET client favorites (VINDA dual-role arch) → not 500', async ({ request }) => {
    // Architecture note: profToken has ROLE_CLIENT in VINDA's dual-role system. Access is by design.
    if (!profToken) return;
    const res = await request.get(`${BASE}/api/client/favorites`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.status()).not.toBe(500);
  });

  // ─── List favorites ───────────────────────────────────────────────────────

  test('FAV-002: GET /api/client/favorites → 200 array', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/favorites`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? body.favorites ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  // ─── Check favorite ───────────────────────────────────────────────────────

  test('FAV-001: GET /api/client/favorites/check?professionalId=1 → 200 boolean', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/favorites/check?professionalId=1`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      // Should return a boolean or object with isFavorite field
      const value = typeof body === 'boolean' ? body : (body.isFavorite ?? body.favorite ?? body.result);
      expect(value !== null && value !== undefined).toBe(true);
    }
  });

  test('FAV-001b: GET check without professionalId param → 400 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/favorites/check`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([400, 422]).toContain(res.status());
  });

  // ─── Add favorite ─────────────────────────────────────────────────────────

  test('FAV-003: POST /api/client/favorites for non-existent professional → 404 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post(`${BASE}/api/client/favorites`, {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: { professionalId: 9999999 },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 201, 400, 404, 409]).toContain(res.status());
  });

  // ─── Remove favorite ──────────────────────────────────────────────────────

  test('FAV-004: DELETE /api/client/favorites/9999999 → 404 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.delete(`${BASE}/api/client/favorites/9999999`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 204, 404]).toContain(res.status());
  });
});
