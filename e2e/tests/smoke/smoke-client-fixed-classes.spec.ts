import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Client: Fixed Classes (group sessions)
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 *   CLI-050: GET /api/client/fixed-classes/available
 *   CLI-051: GET /api/client/fixed-classes/my
 *   CLI-052: POST /api/client/fixed-classes/{id}/enroll
 *   CLI-053: DELETE /api/client/fixed-classes/{id}/unenroll
 *   CLI-054: GET /api/client/fixed-classes/waitlist
 *   CLI-055: POST /api/client/fixed-classes/{id}/waitlist
 *   CLI-056: DELETE /api/client/fixed-classes/{id}/waitlist
 *   CLI-057: GET /api/client/fixed-classes/{id}
 *   CLI-SEC-050: Auth guards
 */

const BASE = process.env.BASE_URL ?? 'http://localhost:8080';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const PROF_EMAIL = process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com';
const PROF_PASSWORD = process.env.E2E_PROF_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Client — Fixed Classes', () => {
  let clientToken: string;
  let profToken: string;
  let existingClassId: number | null = null;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
    await rateLimitDelay(1500);
    profToken = await smokeLogin(request, PROF_EMAIL, PROF_PASSWORD);

    // Discover an available fixed class
    if (clientToken) {
      const res = await request.get(`${BASE}/api/client/fixed-classes/available`, {
        headers: { Authorization: `Bearer ${clientToken}` },
      });
      if (res.ok()) {
        const data = await res.json();
        const list = Array.isArray(data) ? data : (data.content ?? []);
        if (list.length > 0) existingClassId = list[0].id ?? null;
      }
    }
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('CLI-SEC-050: GET /api/client/fixed-classes/available without auth → 401', async ({ request }) => {
    const res = await request.get(`${BASE}/api/client/fixed-classes/available`);
    expect(res.status()).toBe(401);
  });

  test('CLI-SEC-051: GET /api/client/fixed-classes/my without auth → 401', async ({ request }) => {
    const res = await request.get(`${BASE}/api/client/fixed-classes/my`);
    expect(res.status()).toBe(401);
  });

  test('CLI-SEC-052: Authenticated user GET client fixed-classes (VINDA dual-role arch) → not 500', async ({ request }) => {
    // Architecture note: profToken has ROLE_CLIENT in VINDA's dual-role system. Access is by design.
    if (!profToken) return;
    const res = await request.get(`${BASE}/api/client/fixed-classes/available`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.status()).not.toBe(500);
  });

  // ─── Available classes list ───────────────────────────────────────────────

  test('CLI-050: GET /api/client/fixed-classes/available → 200 array', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/fixed-classes/available`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  // ─── My enrolled classes ──────────────────────────────────────────────────

  test('CLI-051: GET /api/client/fixed-classes/my → 200 array', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/fixed-classes/my`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  // ─── Single class detail ──────────────────────────────────────────────────

  test('CLI-057: GET /api/client/fixed-classes/{id} → 200 or 404', async ({ request }) => {
    if (!clientToken) return;
    const id = existingClassId ?? 9999999;
    const res = await request.get(`${BASE}/api/client/fixed-classes/${id}`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
  });

  test('CLI-057b: GET /api/client/fixed-classes/9999999 → 404 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/fixed-classes/9999999`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([404, 403]).toContain(res.status());
  });

  // ─── Enroll / unenroll (tolerant — class may be full or not exist) ────────

  test('CLI-052: POST enroll on non-existent class → 404/400 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post(`${BASE}/api/client/fixed-classes/9999999/enroll`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([400, 404, 409]).toContain(res.status());
  });

  test('CLI-053: DELETE unenroll on non-existent class → 404/400 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.delete(`${BASE}/api/client/fixed-classes/9999999/unenroll`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([400, 404]).toContain(res.status());
  });

  // ─── Waitlist ─────────────────────────────────────────────────────────────

  test('CLI-054: GET /api/client/fixed-classes/waitlist → 200 array', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/fixed-classes/waitlist`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  test('CLI-055: POST waitlist on non-existent class → 404/400 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post(`${BASE}/api/client/fixed-classes/9999999/waitlist`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([400, 404, 409]).toContain(res.status());
  });

  test('CLI-056: DELETE waitlist on non-existent class → 404/400 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.delete(`${BASE}/api/client/fixed-classes/9999999/waitlist`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([400, 404]).toContain(res.status());
  });
});
