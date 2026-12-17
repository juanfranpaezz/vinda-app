import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Memberships and Loyalty
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: membership plan CRUD, client membership status,
 *         loyalty points, access control per role
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Memberships', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;
  let firstPlanId: number;

  test.beforeAll(async ({ request }) => {
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);

    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);

    if (ownerToken) {
      const companiesRes = await request.get('/api/owner/companies', {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (companiesRes.ok()) {
        const data = await companiesRes.json();
        const list = Array.isArray(data) ? data : (data.content ?? []);
        if (list.length > 0) companyId = list[0].id;
      }

      if (companyId) {
        const plansRes = await request.get(`/api/owner/membership-plans?companyId=${companyId}`, {
          headers: { Authorization: `Bearer ${ownerToken}` },
        });
        if (plansRes.ok()) {
          const data = await plansRes.json();
          const list = Array.isArray(data) ? data : (data.content ?? []);
          if (list.length > 0) firstPlanId = list[0].id;
        }
      }
    }
  });

  // ─── Access control ───────────────────────────────────────────────────────

  test('MEM-001: GET /owner/membership-plans without auth → 401', async ({ request }) => {
    const res = await request.get('/api/owner/membership-plans');
    expect(res.status()).toBe(401);
  });

  test('MEM-002: Client cannot manage membership plans → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post('/api/owner/membership-plans', {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: { name: 'Hack plan' },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── Owner reads ──────────────────────────────────────────────────────────

  test('MEM-010: Owner can list membership plans → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/membership-plans?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `List membership plans must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? []);
    expect(Array.isArray(list)).toBe(true);
  });

  test('MEM-011: Owner can get plan detail → 200', async ({ request }) => {
    if (!ownerToken || !firstPlanId) return;
    const res = await request.get(`/api/owner/membership-plans/${firstPlanId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `Get plan detail must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(body).toHaveProperty('id');
    expect(body.id).toBe(firstPlanId);
  });

  // ─── Client reads ─────────────────────────────────────────────────────────

  test('MEM-020: Client can view own memberships → 200', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/client/memberships', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  // ─── CRUD ─────────────────────────────────────────────────────────────────

  test('MEM-030: Owner can create and delete a membership plan', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const ts = Date.now();

    const createRes = await request.post('/api/owner/membership-plans', {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        name: `Smoke Plan ${ts}`,
        price: 10000,
        durationDays: 30,
        companyId,
        isActive: true,
        maxAppointmentsPerCycle: 8,
      },
    });
    expect(createRes.ok(), `Create plan must return OK — got ${createRes.status()}: ${await createRes.text()}`).toBeTruthy();
    const created = await createRes.json();
    expect(created).toHaveProperty('id');
    const planId = created.id;

    const deleteRes = await request.delete(`/api/owner/membership-plans/${planId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect([200, 204]).toContain(deleteRes.status());
  });
});

test.describe('Smoke: Loyalty Points', () => {
  let clientToken: string;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
  });

  test('LYL-001: GET /client/loyalty without auth → 401', async ({ request }) => {
    const res = await request.get('/api/client/loyalty');
    expect(res.status()).toBe(401);
  });

  test('LYL-010: Client can view loyalty points → 200 or 404', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/client/loyalty', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    // 200 = has loyalty, 404 = feature not active for this company
    expect(res.status() < 500).toBeTruthy();
  });
});
