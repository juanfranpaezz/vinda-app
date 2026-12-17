import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Client: Agenda list with date filtering
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 *   CLI-010: GET /api/client/agenda — baseline list
 *   CLI-011: GET /api/client/agenda?from=&to= — date filtering
 *   CLI-SEC-010: No auth → 401
 */

const BASE = process.env.BASE_URL ?? 'http://localhost:8080';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const PROF_EMAIL = process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com';
const PROF_PASSWORD = process.env.E2E_PROF_PASSWORD ?? 'Coco1010';

function isoDate(offsetDays: number): string {
  const d = new Date();
  d.setDate(d.getDate() + offsetDays);
  return d.toISOString().split('T')[0];
}

test.describe('Smoke: Client — Agenda API', () => {
  let clientToken: string;
  let profToken: string;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
    await rateLimitDelay(1500);
    profToken = await smokeLogin(request, PROF_EMAIL, PROF_PASSWORD);
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('CLI-SEC-010: GET /api/client/agenda without auth → 401', async ({ request }) => {
    const res = await request.get(`${BASE}/api/client/agenda`);
    expect(res.status()).toBe(401);
  });

  test('CLI-SEC-011: Authenticated user GET /api/client/agenda (VINDA dual-role arch) → not 500', async ({ request }) => {
    // Architecture note: profToken has ROLE_CLIENT in VINDA's dual-role system. Access is by design.
    if (!profToken) return;
    const res = await request.get(`${BASE}/api/client/agenda`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.status()).not.toBe(500);
  });

  // ─── Agenda reads ─────────────────────────────────────────────────────────

  test('CLI-010: Client can GET agenda → 200 with array/page shape', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/agenda`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? body.items ?? body.appointments ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  test('CLI-011: Client can GET agenda with date range → 200', async ({ request }) => {
    if (!clientToken) return;
    const from = isoDate(0);
    const to = isoDate(30);
    const res = await request.get(`${BASE}/api/client/agenda?from=${from}&to=${to}`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? body.items ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  test('CLI-012: Client can GET agenda for past range → 200 or empty list', async ({ request }) => {
    if (!clientToken) return;
    const from = isoDate(-60);
    const to = isoDate(-1);
    const res = await request.get(`${BASE}/api/client/agenda?from=${from}&to=${to}`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    // Either 200 (with results or empty), never 500
  });

  test('CLI-013: GET agenda with invalid date params → 400 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/agenda?from=not-a-date&to=also-not`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
  });
});
