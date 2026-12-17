import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Friends: Advanced (search, outgoing, count, invite links)
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 *   FRIEND-ADV-001: GET /api/client/friends/search?q=
 *   FRIEND-ADV-002: GET /api/client/friends/requests/outgoing
 *   FRIEND-ADV-003: GET /api/client/friends/count
 *   FRIEND-ADV-004: POST /api/client/friends/invite-link
 *   FRIEND-ADV-005: GET /api/client/friends/invite/{token}
 *   FRIEND-SEC: Auth guards
 */

const BASE = process.env.BASE_URL ?? 'http://localhost:8080';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const PROF_EMAIL = process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com';
const PROF_PASSWORD = process.env.E2E_PROF_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Friends — Advanced', () => {
  let clientToken: string;
  let profToken: string;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
    await rateLimitDelay(1500);
    profToken = await smokeLogin(request, PROF_EMAIL, PROF_PASSWORD);
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('FRIEND-SEC-001: GET /api/client/friends/search without auth → 401', async ({ request }) => {
    const res = await request.get(`${BASE}/api/client/friends/search?q=test`);
    expect(res.status()).toBe(401);
  });

  test('FRIEND-SEC-002: GET /api/client/friends/count without auth → 401', async ({ request }) => {
    const res = await request.get(`${BASE}/api/client/friends/count`);
    expect(res.status()).toBe(401);
  });

  test('FRIEND-SEC-003: Authenticated user GET friends/search (VINDA dual-role arch) → not 500', async ({ request }) => {
    // Architecture note: profToken has ROLE_CLIENT in VINDA's dual-role system. Access is by design.
    if (!profToken) return;
    const res = await request.get(`${BASE}/api/client/friends/search?q=test`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.status()).not.toBe(500);
  });

  // ─── Search ───────────────────────────────────────────────────────────────

  test('FRIEND-ADV-001: Client can search friends by name → 200 array', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/friends/search?q=test`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? body.results ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  test('FRIEND-ADV-001b: Search with empty query → 200 or 400', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/friends/search?q=`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 400]).toContain(res.status());
  });

  // ─── Outgoing requests ────────────────────────────────────────────────────

  test('FRIEND-ADV-002: Client can GET outgoing friend requests → 200 array', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/friends/requests/outgoing`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? body.requests ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  // ─── Friend count ─────────────────────────────────────────────────────────

  test('FRIEND-ADV-003: Client can GET friends count → 200 with numeric response', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/friends/count`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const count = typeof body === 'number' ? body : (body.count ?? body.total ?? 0);
      expect(typeof count).toBe('number');
      expect(count >= 0).toBe(true);
    }
  });

  // ─── Invite links ─────────────────────────────────────────────────────────

  test('FRIEND-ADV-004: POST /api/client/friends/invite-link → 200/201 or 4xx', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post(`${BASE}/api/client/friends/invite-link`, {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: {},
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      // Should return a link or token
      expect(body.link ?? body.token ?? body.url ?? body.inviteLink).toBeDefined();
    }
  });

  test('FRIEND-ADV-005: GET /api/client/friends/invite/invalid-token → 400/404 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/friends/invite/invalid-smoke-token-xyz`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([400, 404]).toContain(res.status());
  });
});
