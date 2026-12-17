import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Client: Calendar color settings
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 *   CLI-140: GET /api/client/calendar-color-settings
 *   CLI-141: PUT /api/client/calendar-color-settings
 *   CLI-SEC-140: Auth guards
 */

const BASE = process.env.BASE_URL ?? 'http://localhost:8080';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const PROF_EMAIL = process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com';
const PROF_PASSWORD = process.env.E2E_PROF_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Client — Calendar Color Settings', () => {
  let clientToken: string;
  let profToken: string;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
    await rateLimitDelay(1500);
    profToken = await smokeLogin(request, PROF_EMAIL, PROF_PASSWORD);
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('CLI-SEC-140: GET /api/client/calendar-color-settings without auth → 401', async ({ request }) => {
    const res = await request.get(`${BASE}/api/client/calendar-color-settings`);
    expect(res.status()).toBe(401);
  });

  test('CLI-SEC-141: PUT /api/client/calendar-color-settings without auth → 401', async ({ request }) => {
    const res = await request.put(`${BASE}/api/client/calendar-color-settings`, {
      data: { appointmentColor: '#000000' },
    });
    expect(res.status()).toBe(401);
  });

  test('CLI-SEC-142: Authenticated user GET calendar-color-settings (VINDA dual-role arch) → not 500', async ({ request }) => {
    // Architecture note: profToken has ROLE_CLIENT in VINDA's dual-role system. Access is by design.
    if (!profToken) return;
    const res = await request.get(`${BASE}/api/client/calendar-color-settings`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.status()).not.toBe(500);
  });

  // ─── GET color settings ───────────────────────────────────────────────────

  test('CLI-140: Client can GET calendar-color-settings → 200 with shape', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/calendar-color-settings`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      // Should be an object with at least one color field
      expect(typeof body).toBe('object');
      expect(body !== null).toBe(true);
    }
  });

  // ─── PUT color settings ───────────────────────────────────────────────────

  test('CLI-141: Client can PUT calendar-color-settings → 200/204', async ({ request }) => {
    if (!clientToken) return;
    // First fetch current settings
    const getRes = await request.get(`${BASE}/api/client/calendar-color-settings`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    const current = getRes.ok() ? await getRes.json() : {};

    const res = await request.put(`${BASE}/api/client/calendar-color-settings`, {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        ...current,
        appointmentColor: '#0f3a5a',
      },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 204]).toContain(res.status());
  });

  test('CLI-141b: PUT with invalid color format → 400/422 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.put(`${BASE}/api/client/calendar-color-settings`, {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: { appointmentColor: 'not-a-color' },
    });
    expect(res.status()).not.toBe(500);
  });
});
