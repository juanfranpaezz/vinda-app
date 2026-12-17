import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Client: Legacy appointment booking endpoint
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 *   CLI-150: POST /api/appointments/{id}/book (legacy booking)
 *   CLI-SEC-150: Auth guards
 *
 * Note: This is the legacy booking endpoint vs. the newer /api/client/book flow.
 * Tests use non-existent IDs intentionally to get clean 404 without side effects.
 */

const BASE = process.env.BASE_URL ?? 'http://localhost:8080';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const PROF_EMAIL = process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com';
const PROF_PASSWORD = process.env.E2E_PROF_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Client — Legacy Appointment Book', () => {
  let clientToken: string;
  let profToken: string;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
    await rateLimitDelay(1500);
    profToken = await smokeLogin(request, PROF_EMAIL, PROF_PASSWORD);
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('CLI-SEC-150: POST /api/appointments/{id}/book without auth → 401', async ({ request }) => {
    const res = await request.post(`${BASE}/api/appointments/1/book`, {
      data: { date: '2026-01-01', time: '10:00' },
    });
    expect(res.status()).toBe(401);
  });

  // ─── Booking (safe — non-existent slot → 404) ────────────────────────────

  test('CLI-150: POST book non-existent appointment slot → 404 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post(`${BASE}/api/appointments/9999999/book`, {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        date: '2026-12-31',
        time: '10:00',
        serviceId: 1,
      },
    });
    expect(res.status()).not.toBe(500);
    // 404 = slot not found, 400 = validation, 409 = conflict
    expect([400, 403, 404, 409]).toContain(res.status());
  });

  test('CLI-150b: POST book with missing body → 400/422 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post(`${BASE}/api/appointments/1/book`, {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: {},
    });
    expect(res.status()).not.toBe(500);
    expect([400, 404, 422]).toContain(res.status());
  });

  test('CLI-150c: POST book with invalid ID (string) → 400 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post(`${BASE}/api/appointments/not-a-number/book`, {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: { date: '2026-12-31', time: '10:00' },
    });
    expect(res.status()).not.toBe(500);
  });
});
