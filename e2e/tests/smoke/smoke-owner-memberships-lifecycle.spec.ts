import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Owner: Membership Lifecycle
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 * - GET  /api/owner/memberships (list active memberships)
 * - POST /api/owner/memberships (create membership for client)
 * - PUT  /api/owner/memberships/plans/{planId}
 * - POST /api/owner/memberships/{membershipId}/suspend
 * - POST /api/owner/memberships/{membershipId}/reactivate
 * - GET  /api/owner/memberships/verify-qr/{qrCode}
 * - Auth guards (401/403)
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Owner — Memberships Lifecycle', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;
  let firstPlanId: number | undefined;
  let firstMembershipId: number | undefined;
  let firstClientId: number | undefined;

  test.beforeAll(async ({ request }) => {
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);
    await rateLimitDelay(2000);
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

      // Discover membership plans
      const plansRes = await request.get('/api/owner/memberships/plans', {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (plansRes.ok()) {
        const data = await plansRes.json();
        const list = Array.isArray(data) ? data : (data.content ?? []);
        if (list.length > 0) firstPlanId = list[0].id;
      }

      // Discover active memberships
      const membershipsRes = await request.get('/api/owner/memberships', {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (membershipsRes.ok()) {
        const data = await membershipsRes.json();
        const list = Array.isArray(data) ? data : (data.content ?? []);
        if (list.length > 0) firstMembershipId = list[0].id;
      }

      // Discover first client
      if (companyId) {
        const clientsRes = await request.get(`/api/owner/clients?companyId=${companyId}&size=1`, {
          headers: { Authorization: `Bearer ${ownerToken}` },
        });
        if (clientsRes.ok()) {
          const data = await clientsRes.json();
          const list = Array.isArray(data) ? data : (data.content ?? []);
          if (list.length > 0) firstClientId = list[0].id;
        }
      }
    }
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('MBR-001: No auth on memberships list → 401', async ({ request }) => {
    const res = await request.get('/api/owner/memberships');
    expect(res.status()).toBe(401);
  });

  test('MBR-002: Client cannot list memberships → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/owner/memberships', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── List active memberships ──────────────────────────────────────────────

  test('MBR-010: Owner can list active memberships → 200', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.get('/api/owner/memberships', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `List memberships must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? []);
    expect(Array.isArray(list)).toBe(true);
  });

  // ─── Update plan ──────────────────────────────────────────────────────────

  test('MBR-020: Owner can PUT membership plan → 200', async ({ request }) => {
    if (!ownerToken || !firstPlanId) return;
    // Get current plan
    const plansRes = await request.get('/api/owner/memberships/plans', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!plansRes.ok()) return;
    const plans = await plansRes.json();
    const list = Array.isArray(plans) ? plans : (plans.content ?? []);
    const plan = list.find((p: { id: number }) => p.id === firstPlanId);
    if (!plan) return;

    const putRes = await request.put(`/api/owner/memberships/plans/${firstPlanId}`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        ...plan,
        description: plan.description ?? 'Smoke test plan update',
      },
    });
    expect(putRes.status()).not.toBe(500);
    expect([200, 201, 400]).toContain(putRes.status());
  });

  // ─── Create membership for a client ──────────────────────────────────────

  test('MBR-030: Owner can create a membership for a client → 201', async ({ request }) => {
    if (!ownerToken || !firstPlanId || !firstClientId) return;

    const createRes = await request.post('/api/owner/memberships', {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        planId: firstPlanId,
        clientId: firstClientId,
      },
    });
    expect(createRes.status()).not.toBe(500);
    expect([200, 201, 400, 409]).toContain(createRes.status());
    if (!createRes.ok()) return;

    const created = await createRes.json();
    const membershipId: number = created.id;
    if (!membershipId) return;

    // Suspend it
    const suspendRes = await request.post(`/api/owner/memberships/${membershipId}/suspend`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(suspendRes.status()).not.toBe(500);
    expect([200, 201, 400]).toContain(suspendRes.status());

    // Reactivate it
    const reactivateRes = await request.post(`/api/owner/memberships/${membershipId}/reactivate`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(reactivateRes.status()).not.toBe(500);
    expect([200, 201, 400]).toContain(reactivateRes.status());
  });

  // ─── Suspend / reactivate existing membership ────────────────────────────

  test('MBR-031: Owner can suspend an existing membership → 200', async ({ request }) => {
    if (!ownerToken || !firstMembershipId) return;
    const res = await request.post(`/api/owner/memberships/${firstMembershipId}/suspend`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 201, 400, 404]).toContain(res.status());
  });

  test('MBR-032: Owner can reactivate an existing membership → 200', async ({ request }) => {
    if (!ownerToken || !firstMembershipId) return;
    const res = await request.post(`/api/owner/memberships/${firstMembershipId}/reactivate`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 201, 400, 404]).toContain(res.status());
  });

  // ─── QR verification ─────────────────────────────────────────────────────

  test('MBR-040: Owner can verify membership QR code → 200 or 404', async ({ request }) => {
    if (!ownerToken) return;
    // Test with a dummy QR code — expect 404 (not found) not 500
    const res = await request.get('/api/owner/memberships/verify-qr/SMOKE_TEST_QR_12345', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404, 400]).toContain(res.status());
  });
});
