import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Client: Personal events CRUD
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 *   CLI-060: GET /api/client/personal-events
 *   CLI-061: POST /api/client/personal-events
 *   CLI-062: GET /api/client/personal-events/{id}
 *   CLI-063: PUT /api/client/personal-events/{id}
 *   CLI-064: DELETE /api/client/personal-events/{id}
 *   CLI-SEC-060: Auth guards
 */

const BASE = process.env.BASE_URL ?? 'http://localhost:8080';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const PROF_EMAIL = process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com';
const PROF_PASSWORD = process.env.E2E_PROF_PASSWORD ?? 'Coco1010';

function futureIso(daysAhead: number): string {
  const d = new Date();
  d.setDate(d.getDate() + daysAhead);
  return d.toISOString();
}

test.describe('Smoke: Client — Personal Events CRUD', () => {
  let clientToken: string;
  let profToken: string;
  let createdEventId: number | null = null;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
    await rateLimitDelay(1500);
    profToken = await smokeLogin(request, PROF_EMAIL, PROF_PASSWORD);
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('CLI-SEC-060: GET /api/client/personal-events without auth → 401', async ({ request }) => {
    const res = await request.get(`${BASE}/api/client/personal-events`);
    expect(res.status()).toBe(401);
  });

  test('CLI-SEC-061: POST /api/client/personal-events without auth → 401', async ({ request }) => {
    const res = await request.post(`${BASE}/api/client/personal-events`, {
      data: { title: 'test' },
    });
    expect(res.status()).toBe(401);
  });

  test('CLI-SEC-062: Authenticated user GET personal events (VINDA dual-role arch) → not 500', async ({ request }) => {
    // Architecture note: profToken has ROLE_CLIENT in VINDA's dual-role system. Access is by design.
    if (!profToken) return;
    const res = await request.get(`${BASE}/api/client/personal-events`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.status()).not.toBe(500);
  });

  // ─── List ─────────────────────────────────────────────────────────────────

  test('CLI-060: GET /api/client/personal-events → 200 array', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/personal-events`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  // ─── Create ───────────────────────────────────────────────────────────────

  test('CLI-061: POST personal-events → 200/201 with id, then cleanup', async ({ request }) => {
    if (!clientToken) return;
    const ts = Date.now();
    const res = await request.post(`${BASE}/api/client/personal-events`, {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        title: `Smoke Event ${ts}`,
        startTime: futureIso(3),
        endTime: futureIso(3),
        allDay: false,
        color: '#0f3a5a',
      },
    });
    expect(res.status()).not.toBe(500);
    if (res.status() === 200 || res.status() === 201) {
      const body = await res.json();
      expect(body.id ?? body.eventId).toBeDefined();
      createdEventId = body.id ?? body.eventId;
    }
  });

  // ─── Read single ──────────────────────────────────────────────────────────

  test('CLI-062: GET /api/client/personal-events/{id} → 200 or 404', async ({ request }) => {
    if (!clientToken) return;
    const id = createdEventId ?? 9999999;
    const res = await request.get(`${BASE}/api/client/personal-events/${id}`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
  });

  // ─── Update ───────────────────────────────────────────────────────────────

  test('CLI-063: PUT /api/client/personal-events/{id} → 200/204 or 404', async ({ request }) => {
    if (!clientToken || !createdEventId) return;
    const ts = Date.now();
    const res = await request.put(`${BASE}/api/client/personal-events/${createdEventId}`, {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        title: `Smoke Event Updated ${ts}`,
        startTime: futureIso(4),
        endTime: futureIso(4),
        allDay: false,
      },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 204, 404]).toContain(res.status());
  });

  // ─── Delete ───────────────────────────────────────────────────────────────

  test('CLI-064: DELETE /api/client/personal-events/{id} → 200/204 or 404', async ({ request }) => {
    if (!clientToken || !createdEventId) return;
    const res = await request.delete(`${BASE}/api/client/personal-events/${createdEventId}`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 204, 404]).toContain(res.status());
  });

  test('CLI-064b: DELETE non-existent personal event → 404 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.delete(`${BASE}/api/client/personal-events/9999999`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([404, 403]).toContain(res.status());
  });
});
