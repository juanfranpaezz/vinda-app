import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Notifications: Mark read, delete
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 *   NOTIF-ACT-001: PATCH /api/notifications/{id}/read
 *   NOTIF-ACT-002: DELETE /api/notifications/{id}
 *   NOTIF-ACT-003: PATCH /api/notifications/read-all
 *   NOTIF-SEC: Auth guards
 */

const BASE = process.env.BASE_URL ?? 'http://localhost:8080';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Notifications — Actions (read, delete)', () => {
  let clientToken: string;
  let existingNotifId: number | null = null;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
    await rateLimitDelay(1000);

    // Discover an existing notification
    if (clientToken) {
      const res = await request.get(`${BASE}/api/notifications`, {
        headers: { Authorization: `Bearer ${clientToken}` },
      });
      if (res.ok()) {
        const data = await res.json();
        const list = Array.isArray(data) ? data : (data.content ?? data.notifications ?? []);
        if (list.length > 0) existingNotifId = list[0].id ?? null;
      }
    }
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('NOTIF-SEC-001: PATCH /api/notifications/{id}/read without auth → 401', async ({ request }) => {
    const res = await request.patch(`${BASE}/api/notifications/1/read`);
    expect(res.status()).toBe(401);
  });

  test('NOTIF-SEC-002: DELETE /api/notifications/{id} without auth → 401', async ({ request }) => {
    const res = await request.delete(`${BASE}/api/notifications/1`);
    expect(res.status()).toBe(401);
  });

  // ─── Mark as read ─────────────────────────────────────────────────────────

  test('NOTIF-ACT-001: PATCH notification/{id}/read → 200/204 or 404', async ({ request }) => {
    if (!clientToken) return;
    const id = existingNotifId ?? 9999999;
    const res = await request.patch(`${BASE}/api/notifications/${id}/read`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 204, 400, 404]).toContain(res.status());
  });

  test('NOTIF-ACT-001b: PATCH non-existent notification/read → 404 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.patch(`${BASE}/api/notifications/9999999/read`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([403, 404]).toContain(res.status());
  });

  // ─── Mark all read ────────────────────────────────────────────────────────

  test('NOTIF-ACT-003: PATCH /api/notifications/read-all → 200/204 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.patch(`${BASE}/api/notifications/read-all`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 204, 404]).toContain(res.status());
  });

  // ─── Delete notification ──────────────────────────────────────────────────

  test('NOTIF-ACT-002: DELETE /api/notifications/{id} → 200/204 or 404', async ({ request }) => {
    if (!clientToken) return;
    const id = existingNotifId ?? 9999999;
    const res = await request.delete(`${BASE}/api/notifications/${id}`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 204, 404]).toContain(res.status());
  });

  test('NOTIF-ACT-002b: DELETE non-existent notification → 404 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.delete(`${BASE}/api/notifications/9999999`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([403, 404]).toContain(res.status());
  });
});
