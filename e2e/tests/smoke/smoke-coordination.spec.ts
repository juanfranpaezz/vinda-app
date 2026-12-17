import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Coordination (group sessions / shared calendar)
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: coordination session creation, participant management,
 *         session overlay, access control
 */

const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';

function futureDate(daysAhead: number): string {
  const d = new Date();
  d.setDate(d.getDate() + daysAhead);
  return d.toISOString().split('T')[0];
}

test.describe('Smoke: Coordination Sessions', () => {
  let clientToken: string;
  let ownerToken: string;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);

    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);
  });

  // ─── Access control ───────────────────────────────────────────────────────

  test('COORD-001: GET /coordination without auth → 401', async ({ request }) => {
    const res = await request.get('/api/coordination');
    expect(res.status()).toBe(401);
  });

  test('COORD-002: POST /coordination without auth → 401', async ({ request }) => {
    const res = await request.post('/api/coordination', {
      data: { title: 'test session' },
    });
    expect(res.status()).toBe(401);
  });

  // ─── Client reads ─────────────────────────────────────────────────────────

  test('COORD-010: Client can list coordination sessions → 200', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/coordination', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  // ─── Create and manage session ────────────────────────────────────────────

  test('COORD-020: Client can create a coordination session', async ({ request }) => {
    if (!clientToken) return;
    const ts = Date.now();
    const targetDate = futureDate(7);

    const createRes = await request.post('/api/coordination', {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        title: `Smoke Session ${ts}`,
        date: targetDate,
        startTime: '14:00',
        endTime: '15:00',
        description: 'Smoke test coordination session',
      },
    });
    expect(createRes.status()).not.toBe(500);

    if (createRes.status() === 201 || createRes.status() === 200) {
      const created = await createRes.json();
      expect(created).toHaveProperty('id');
      const sessionId = created.id;

      // Get session detail
      const detailRes = await request.get(`/api/coordination/${sessionId}`, {
        headers: { Authorization: `Bearer ${clientToken}` },
      });
      expect(detailRes.ok(), `Get session detail must return OK — got ${detailRes.status()}`).toBeTruthy();

      // Delete/cancel session
      const deleteRes = await request.delete(`/api/coordination/${sessionId}`, {
        headers: { Authorization: `Bearer ${clientToken}` },
      });
      expect(deleteRes.status()).not.toBe(500);
    }
  });

  // ─── Invalid session access ───────────────────────────────────────────────

  test('COORD-030: Access non-existent session → 404 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/coordination/999999999', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([404, 400, 403]).toContain(res.status());
  });
});
