import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Coordination: Advanced features
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 *   COORD-ADV-001: POST /api/coordination/{id}/join
 *   COORD-ADV-002: POST /api/coordination/{id}/decline
 *   COORD-ADV-003: DELETE /api/coordination/{id} (delete session)
 *   COORD-ADV-004: GET /api/coordination/overlay
 *   COORD-ADV-005: GET /api/coordination/ghost-blocks
 *   COORD-ADV-006: GET /api/coordination/proposals
 *   COORD-SEC: Auth guards
 */

const BASE = process.env.BASE_URL ?? 'http://localhost:8080';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const PROF_EMAIL = process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com';
const PROF_PASSWORD = process.env.E2E_PROF_PASSWORD ?? 'Coco1010';

function futureDate(daysAhead: number): string {
  const d = new Date();
  d.setDate(d.getDate() + daysAhead);
  return d.toISOString().split('T')[0];
}

test.describe('Smoke: Coordination — Advanced', () => {
  let clientToken: string;
  let profToken: string;
  let sessionId: number | null = null;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
    await rateLimitDelay(1500);
    profToken = await smokeLogin(request, PROF_EMAIL, PROF_PASSWORD);

    // Create a coordination session to work with
    if (clientToken) {
      const ts = Date.now();
      const res = await request.post(`${BASE}/api/coordination`, {
        headers: {
          Authorization: `Bearer ${clientToken}`,
          'Content-Type': 'application/json',
        },
        data: {
          title: `Smoke Advanced Session ${ts}`,
          date: futureDate(10),
          startTime: '15:00',
          endTime: '16:00',
          description: 'Smoke test advanced coordination',
        },
      });
      if (res.ok()) {
        const body = await res.json();
        sessionId = body.id ?? null;
      }
    }
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('COORD-SEC-010: POST join without auth → 401', async ({ request }) => {
    const res = await request.post(`${BASE}/api/coordination/1/join`);
    expect(res.status()).toBe(401);
  });

  test('COORD-SEC-011: POST decline without auth → 401', async ({ request }) => {
    const res = await request.post(`${BASE}/api/coordination/1/decline`);
    expect(res.status()).toBe(401);
  });

  test('COORD-SEC-012: GET overlay without auth → 401', async ({ request }) => {
    const res = await request.get(`${BASE}/api/coordination/overlay`);
    expect(res.status()).toBe(401);
  });

  // ─── Join / Decline ───────────────────────────────────────────────────────

  test('COORD-ADV-001: POST join own session → 200 or 4xx not 500', async ({ request }) => {
    if (!clientToken) return;
    const id = sessionId ?? 9999999;
    const res = await request.post(`${BASE}/api/coordination/${id}/join`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    // Owner joining own session may be 400 (already member), 200, or 404
    expect([200, 204, 400, 404, 409]).toContain(res.status());
  });

  test('COORD-ADV-002: POST decline non-existent session → 404 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post(`${BASE}/api/coordination/9999999/decline`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([400, 403, 404]).toContain(res.status());
  });

  // ─── Delete session ───────────────────────────────────────────────────────

  test('COORD-ADV-003: DELETE own session → 200/204 or 404', async ({ request }) => {
    if (!clientToken || !sessionId) return;
    const res = await request.delete(`${BASE}/api/coordination/${sessionId}`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 204, 404]).toContain(res.status());
    // Session consumed — clear id
    if (res.status() === 200 || res.status() === 204) sessionId = null;
  });

  // ─── Overlay (shared calendar view) ──────────────────────────────────────

  test('COORD-ADV-004: GET /api/coordination/overlay → 200 not 500', async ({ request }) => {
    if (!clientToken) return;
    const from = futureDate(0);
    const to = futureDate(14);
    const res = await request.get(`${BASE}/api/coordination/overlay?from=${from}&to=${to}`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? body.events ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  // ─── Ghost blocks ─────────────────────────────────────────────────────────

  test('COORD-ADV-005: GET /api/coordination/ghost-blocks → 200 or 4xx not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/coordination/ghost-blocks`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      expect(Array.isArray(body) || typeof body === 'object').toBe(true);
    }
  });

  // ─── Proposals ────────────────────────────────────────────────────────────

  test('COORD-ADV-006: GET /api/coordination/proposals → 200 or 4xx not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/coordination/proposals`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? body.proposals ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });
});
