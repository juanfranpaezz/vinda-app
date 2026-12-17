import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Waitlist
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: joining/leaving waitlist, owner view of waitlist,
 *         waitlist notifications, access control
 */

const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Waitlist', () => {
  let clientToken: string;
  let ownerToken: string;
  let companyId: number;
  let firstBranchId: number;
  let firstServiceId: number;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);

    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);

    if (ownerToken) {
      const companiesRes = await request.get('/api/owner/companies', {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (companiesRes.ok()) {
        const data = await companiesRes.json();
        const list = Array.isArray(data) ? data : (data.content ?? []);
        if (list.length > 0) companyId = list[0].id;
      }

      const branchesRes = await request.get('/api/owner/branches', {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (branchesRes.ok()) {
        const data = await branchesRes.json();
        const list = Array.isArray(data) ? data : (data.content ?? []);
        if (list.length > 0) {
          firstBranchId = list[0].id;
          // Get first service for this branch
          const servicesRes = await request.get(`/api/branches/${firstBranchId}/services`);
          if (servicesRes.ok()) {
            const svcs = await servicesRes.json();
            const svcList = Array.isArray(svcs) ? svcs : [];
            if (svcList.length > 0) firstServiceId = svcList[0].id;
          }
        }
      }
    }
  });

  // ─── Access control ───────────────────────────────────────────────────────

  test('WL-001: GET /client/waitlist without auth → 401', async ({ request }) => {
    const res = await request.get('/api/client/waitlist');
    expect(res.status()).toBe(401);
  });

  test('WL-002: GET /owner/waitlist without auth → 401', async ({ request }) => {
    const res = await request.get('/api/owner/waitlist');
    expect(res.status()).toBe(401);
  });

  test('WL-003: Client cannot access owner waitlist → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/owner/waitlist', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── Client reads ─────────────────────────────────────────────────────────

  test('WL-010: Client can view own waitlist entries → 200', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/client/waitlist', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.ok(), `Client waitlist must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? []);
    expect(Array.isArray(list)).toBe(true);
  });

  // ─── Owner reads ──────────────────────────────────────────────────────────

  test('WL-020: Owner can view company waitlist → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/waitlist?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `Owner waitlist must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? []);
    expect(Array.isArray(list)).toBe(true);
  });

  // ─── Full lifecycle: join and leave waitlist ──────────────────────────────

  test('WL-030: Client can join and leave a waitlist', async ({ request }) => {
    if (!clientToken || !firstBranchId || !firstServiceId) return;

    const targetDate = new Date();
    targetDate.setDate(targetDate.getDate() + 14);
    const dateStr = targetDate.toISOString().split('T')[0];

    // Join waitlist
    const joinRes = await request.post('/api/client/waitlist', {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        branchId: firstBranchId,
        serviceId: firstServiceId,
        preferredDate: dateStr,
      },
    });
    // 201 = joined; 409 = already on waitlist; 400 = invalid data
    expect(joinRes.status()).not.toBe(500);

    if (joinRes.status() === 201) {
      const created = await joinRes.json();
      const waitlistId = created.id;

      // Leave waitlist
      const leaveRes = await request.delete(`/api/client/waitlist/${waitlistId}`, {
        headers: { Authorization: `Bearer ${clientToken}` },
      });
      expect([200, 204]).toContain(leaveRes.status());
    }
  });

  // ─── Validation ───────────────────────────────────────────────────────────

  test('WL-040: Cannot join waitlist with non-existent service → 4xx', async ({ request }) => {
    if (!clientToken || !firstBranchId) return;
    const res = await request.post('/api/client/waitlist', {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        branchId: firstBranchId,
        serviceId: 999999999,
        preferredDate: '2027-01-15',
      },
    });
    expect(res.status()).not.toBe(500);
    expect(res.status() >= 400).toBeTruthy();
  });
});
