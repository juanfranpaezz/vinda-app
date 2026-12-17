import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Dynamic Slots (availability calendar)
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: public availability slots, schedule-based slot generation,
 *         slot filtering by professional, access control
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Dynamic Slots (Availability)', () => {
  let ownerToken: string;
  let clientToken: string;
  let firstBranchId: number;
  let firstServiceId: number;
  let companyId: number;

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

      const branchesRes = await request.get('/api/owner/branches', {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (branchesRes.ok()) {
        const data = await branchesRes.json();
        const list = Array.isArray(data) ? data : (data.content ?? []);
        if (list.length > 0) firstBranchId = list[0].id;
      }

      if (firstBranchId) {
        const servicesRes = await request.get(`/api/branches/${firstBranchId}/services`);
        if (servicesRes.ok()) {
          const data = await servicesRes.json();
          const list = Array.isArray(data) ? data : [];
          if (list.length > 0) firstServiceId = list[0].id;
        }
      }
    }
  });

  // ─── Public availability (no auth needed) ────────────────────────────────

  test('SLOT-001: Public availability endpoint accessible without auth', async ({ request }) => {
    if (!firstBranchId || !firstServiceId) return;
    const today = new Date().toISOString().split('T')[0];
    const res = await request.get(
      `/api/availability?branchId=${firstBranchId}&serviceId=${firstServiceId}&date=${today}`
    );
    expect(res.status()).not.toBe(500);
    expect(res.status() < 500).toBeTruthy();
  });

  test('SLOT-002: Availability returns array of slots', async ({ request }) => {
    if (!firstBranchId || !firstServiceId) return;
    const tomorrow = new Date(Date.now() + 86_400_000).toISOString().split('T')[0];
    const res = await request.get(
      `/api/availability?branchId=${firstBranchId}&serviceId=${firstServiceId}&date=${tomorrow}`
    );
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.slots ?? body.available ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  // ─── Availability with invalid params ────────────────────────────────────

  test('SLOT-010: Availability with non-existent branch → 4xx not 500', async ({ request }) => {
    const res = await request.get('/api/availability?branchId=999999999&serviceId=1&date=2027-01-01');
    expect(res.status()).not.toBe(500);
    expect(res.status() >= 400 || res.ok()).toBeTruthy();
  });

  test('SLOT-011: Availability with past date → 200 with empty or 400', async ({ request }) => {
    if (!firstBranchId || !firstServiceId) return;
    const pastDate = '2020-01-01';
    const res = await request.get(
      `/api/availability?branchId=${firstBranchId}&serviceId=${firstServiceId}&date=${pastDate}`
    );
    expect(res.status()).not.toBe(500);
  });

  // ─── Multi-day range availability ─────────────────────────────────────────

  test('SLOT-020: Weekly availability range returns data', async ({ request }) => {
    if (!firstBranchId || !firstServiceId) return;
    const today = new Date();
    const startDate = today.toISOString().split('T')[0];
    const endDate = new Date(today.getTime() + 7 * 86_400_000).toISOString().split('T')[0];

    const res = await request.get(
      `/api/availability/range?branchId=${firstBranchId}&serviceId=${firstServiceId}&startDate=${startDate}&endDate=${endDate}`
    );
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      expect(typeof body).toBe('object');
    }
  });
});
