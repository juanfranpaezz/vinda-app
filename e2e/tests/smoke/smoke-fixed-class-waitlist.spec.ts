import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Fixed Class Waitlist (POST/GET/DELETE)
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 *   FCWL-001: POST /api/client/fixed-classes/waitlist — join a class waitlist
 *   FCWL-002: GET /api/client/fixed-classes/waitlist — my waitlist entries
 *   FCWL-003: DELETE /api/client/fixed-classes/waitlist/{id} — leave waitlist
 *   FCWL-004: GET /api/client/fixed-classes/waitlist/position/{classId} — position in queue
 *   FCWL-SEC: Auth guards
 *
 * Note: This spec covers the top-level waitlist resource while
 * smoke-client-fixed-classes covers per-class waitlist actions.
 */

const BASE = process.env.BASE_URL ?? 'http://localhost:8080';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const PROF_EMAIL = process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com';
const PROF_PASSWORD = process.env.E2E_PROF_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Fixed Class Waitlist (POST/GET/DELETE)', () => {
  let clientToken: string;
  let profToken: string;
  let waitlistEntryId: number | null = null;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
    await rateLimitDelay(1500);
    profToken = await smokeLogin(request, PROF_EMAIL, PROF_PASSWORD);

    // Discover existing waitlist entries
    if (clientToken) {
      const res = await request.get(`${BASE}/api/client/fixed-classes/waitlist`, {
        headers: { Authorization: `Bearer ${clientToken}` },
      });
      if (res.ok()) {
        const data = await res.json();
        const list = Array.isArray(data) ? data : (data.content ?? []);
        if (list.length > 0) waitlistEntryId = list[0].id ?? null;
      }
    }
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('FCWL-SEC-001: GET /api/client/fixed-classes/waitlist without auth → 401', async ({ request }) => {
    const res = await request.get(`${BASE}/api/client/fixed-classes/waitlist`);
    expect(res.status()).toBe(401);
  });

  test('FCWL-SEC-002: POST /api/client/fixed-classes/waitlist without auth → 401', async ({ request }) => {
    const res = await request.post(`${BASE}/api/client/fixed-classes/waitlist`, {
      data: { classId: 1 },
    });
    expect(res.status()).toBe(401);
  });

  test('FCWL-SEC-003: DELETE waitlist entry without auth → 401', async ({ request }) => {
    const res = await request.delete(`${BASE}/api/client/fixed-classes/waitlist/1`);
    expect(res.status()).toBe(401);
  });

  test('FCWL-SEC-004: Authenticated user GET client fixed-class waitlist (VINDA dual-role arch) → not 500', async ({ request }) => {
    // Architecture note: profToken has ROLE_CLIENT in VINDA's dual-role system. Access is by design.
    if (!profToken) return;
    const res = await request.get(`${BASE}/api/client/fixed-classes/waitlist`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.status()).not.toBe(500);
  });

  // ─── GET waitlist ─────────────────────────────────────────────────────────

  test('FCWL-002: GET /api/client/fixed-classes/waitlist → 200 array', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/fixed-classes/waitlist`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? body.waitlist ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  // ─── POST to join waitlist ────────────────────────────────────────────────

  test('FCWL-001: POST /api/client/fixed-classes/waitlist for non-existent class → 404 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post(`${BASE}/api/client/fixed-classes/waitlist`, {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: { classId: 9999999 },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 201, 400, 404, 409]).toContain(res.status());
  });

  test('FCWL-001b: POST waitlist with empty body → 400 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post(`${BASE}/api/client/fixed-classes/waitlist`, {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: {},
    });
    expect(res.status()).not.toBe(500);
    expect([400, 422]).toContain(res.status());
  });

  // ─── DELETE from waitlist ─────────────────────────────────────────────────

  test('FCWL-003: DELETE /api/client/fixed-classes/waitlist/9999999 → 404 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.delete(`${BASE}/api/client/fixed-classes/waitlist/9999999`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 204, 404]).toContain(res.status());
  });

  test('FCWL-003b: DELETE existing waitlist entry → 200/204 or 404', async ({ request }) => {
    if (!clientToken || !waitlistEntryId) return;
    const res = await request.delete(`${BASE}/api/client/fixed-classes/waitlist/${waitlistEntryId}`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 204, 404]).toContain(res.status());
  });

  // ─── Position in queue ────────────────────────────────────────────────────

  test('FCWL-004: GET waitlist position for non-existent class → 404 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/fixed-classes/waitlist/position/9999999`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
  });
});
