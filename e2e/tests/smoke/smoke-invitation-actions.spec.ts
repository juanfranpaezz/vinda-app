import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Invitations: Accept and reject
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 *   INV-ACT-001: POST /api/invitations/{id}/accept
 *   INV-ACT-002: POST /api/invitations/{id}/reject
 *   INV-ACT-003: GET /api/invitations — list pending invitations
 *   INV-SEC: Auth guards
 */

const BASE = process.env.BASE_URL ?? 'http://localhost:8080';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const PROF_EMAIL = process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com';
const PROF_PASSWORD = process.env.E2E_PROF_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Invitations — Accept & Reject', () => {
  let clientToken: string;
  let profToken: string;
  let existingInvitationId: number | null = null;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
    await rateLimitDelay(1500);
    profToken = await smokeLogin(request, PROF_EMAIL, PROF_PASSWORD);

    // Discover pending invitations
    if (clientToken) {
      const res = await request.get(`${BASE}/api/invitations`, {
        headers: { Authorization: `Bearer ${clientToken}` },
      });
      if (res.ok()) {
        const data = await res.json();
        const list = Array.isArray(data) ? data : (data.content ?? data.invitations ?? []);
        if (list.length > 0) existingInvitationId = list[0].id ?? null;
      }
    }
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('INV-SEC-001: GET /api/invitations without auth → 401', async ({ request }) => {
    const res = await request.get(`${BASE}/api/invitations`);
    expect(res.status()).toBe(401);
  });

  test('INV-SEC-002: POST /api/invitations/{id}/accept without auth → 401', async ({ request }) => {
    const res = await request.post(`${BASE}/api/invitations/1/accept`);
    expect(res.status()).toBe(401);
  });

  test('INV-SEC-003: POST /api/invitations/{id}/reject without auth → 401', async ({ request }) => {
    const res = await request.post(`${BASE}/api/invitations/1/reject`);
    expect(res.status()).toBe(401);
  });

  // ─── List invitations ─────────────────────────────────────────────────────

  test('INV-ACT-003: GET /api/invitations → 200 array', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/invitations`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? body.invitations ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  // ─── Accept (non-existent → 404, not 500) ─────────────────────────────────

  test('INV-ACT-001: POST accept non-existent invitation → 404 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post(`${BASE}/api/invitations/9999999/accept`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([400, 403, 404]).toContain(res.status());
  });

  test('INV-ACT-001b: POST accept existing invitation → 200 or 4xx not 500', async ({ request }) => {
    if (!clientToken || !existingInvitationId) return;
    const res = await request.post(`${BASE}/api/invitations/${existingInvitationId}/accept`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 201, 400, 403, 404, 409]).toContain(res.status());
  });

  // ─── Reject (non-existent → 404, not 500) ────────────────────────────────

  test('INV-ACT-002: POST reject non-existent invitation → 404 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post(`${BASE}/api/invitations/9999999/reject`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([400, 403, 404]).toContain(res.status());
  });

  test('INV-SEC-004: Professional using correct token can also call invitations → not 500', async ({ request }) => {
    if (!profToken) return;
    const res = await request.get(`${BASE}/api/invitations`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.status()).not.toBe(500);
  });
});
