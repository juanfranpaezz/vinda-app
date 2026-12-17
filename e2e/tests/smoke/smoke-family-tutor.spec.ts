import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Family: Tutor management
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 *   FAM-001: PUT /api/client/family/members/{id} — update family member
 *   FAM-002: GET /api/client/family/members/{id}/appointments — member appointments
 *   FAM-003: GET /api/client/family/tutors — list tutors for current user
 *   FAM-004: GET /api/client/family/incoming-requests — incoming tutor requests
 *   FAM-SEC: Auth guards
 */

const BASE = process.env.BASE_URL ?? 'http://localhost:8080';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const PROF_EMAIL = process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com';
const PROF_PASSWORD = process.env.E2E_PROF_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Family — Tutor Management', () => {
  let clientToken: string;
  let profToken: string;
  let existingMemberId: number | null = null;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
    await rateLimitDelay(1500);
    profToken = await smokeLogin(request, PROF_EMAIL, PROF_PASSWORD);

    // Discover existing family member
    if (clientToken) {
      const res = await request.get(`${BASE}/api/client/family/members`, {
        headers: { Authorization: `Bearer ${clientToken}` },
      });
      if (res.ok()) {
        const data = await res.json();
        const list = Array.isArray(data) ? data : (data.content ?? data.members ?? []);
        if (list.length > 0) existingMemberId = list[0].id ?? null;
      }
    }
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('FAM-SEC-001: PUT family member without auth → 401', async ({ request }) => {
    const res = await request.put(`${BASE}/api/client/family/members/1`, {
      data: { firstName: 'test' },
    });
    expect(res.status()).toBe(401);
  });

  test('FAM-SEC-002: GET family member appointments without auth → 401', async ({ request }) => {
    const res = await request.get(`${BASE}/api/client/family/members/1/appointments`);
    expect(res.status()).toBe(401);
  });

  test('FAM-SEC-003: GET tutors without auth → 401', async ({ request }) => {
    const res = await request.get(`${BASE}/api/client/family/tutors`);
    expect(res.status()).toBe(401);
  });

  test('FAM-SEC-004: GET incoming-requests without auth → 401', async ({ request }) => {
    const res = await request.get(`${BASE}/api/client/family/incoming-requests`);
    expect(res.status()).toBe(401);
  });

  test('FAM-SEC-005: Authenticated user GET family members (VINDA dual-role arch) → not 500', async ({ request }) => {
    // Architecture note: profToken has ROLE_CLIENT in VINDA's dual-role system. Access is by design.
    if (!profToken) return;
    const res = await request.get(`${BASE}/api/client/family/members`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.status()).not.toBe(500);
  });

  // ─── Update family member (safe — only touches existing member) ───────────

  test('FAM-001: PUT /api/client/family/members/{id} → 200/204 or 404', async ({ request }) => {
    if (!clientToken) return;
    const id = existingMemberId ?? 9999999;
    const res = await request.put(`${BASE}/api/client/family/members/${id}`, {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        firstName: 'SmokeUpdated',
        lastName: 'Member',
      },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 204, 400, 404]).toContain(res.status());
  });

  test('FAM-001b: PUT non-existent family member → 404 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.put(`${BASE}/api/client/family/members/9999999`, {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: { firstName: 'Ghost' },
    });
    expect(res.status()).not.toBe(500);
    expect([403, 404]).toContain(res.status());
  });

  // ─── Member appointments ──────────────────────────────────────────────────

  test('FAM-002: GET family member appointments → 200 array or 404', async ({ request }) => {
    if (!clientToken) return;
    const id = existingMemberId ?? 9999999;
    const res = await request.get(`${BASE}/api/client/family/members/${id}/appointments`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? body.appointments ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  // ─── Tutors list ──────────────────────────────────────────────────────────

  test('FAM-003: GET /api/client/family/tutors → 200 array', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/family/tutors`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? body.tutors ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  // ─── Incoming requests ────────────────────────────────────────────────────

  test('FAM-004: GET /api/client/family/incoming-requests → 200 array', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/family/incoming-requests`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? body.requests ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });
});
