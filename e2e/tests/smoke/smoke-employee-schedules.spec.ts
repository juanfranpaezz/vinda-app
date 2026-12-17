import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Employee Schedules (scheduleOnly flag)
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: owner can list assignments with scheduleOnly flag,
 *         list schedule-only employees, auth guards per role.
 *
 * Converted from: employee-schedules.spec.ts
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Employee Schedules', () => {
  let ownerToken: string;
  let clientToken: string;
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
    }
  });

  // ─── Access control ───────────────────────────────────────────────────────

  test('ES-001: GET assignments without auth → 401', async ({ request }) => {
    const res = await request.get('/api/owner/employee-schedules/1/assignments');
    expect(res.status()).toBe(401);
  });

  test('ES-002: Client cannot access employee assignments → 403', async ({ request }) => {
    if (!clientToken || !companyId) return;
    const res = await request.get(`/api/owner/employee-schedules/${companyId}/assignments`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  test('ES-003: PUT toggle scheduleOnly without auth → 401', async ({ request }) => {
    const res = await request.put('/api/owner/employee-schedules/1/toggle/1', {
      data: { scheduleOnly: true },
    });
    expect(res.status()).toBe(401);
  });

  test('ES-004: GET /employee/my-schedule without auth → 401', async ({ request }) => {
    const res = await request.get('/api/employee/my-schedule?companyId=1');
    expect(res.status()).toBe(401);
  });

  // ─── Owner reads ──────────────────────────────────────────────────────────

  test('ES-010: Owner can list employee assignments → array with scheduleOnly field', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/employee-schedules/${companyId}/assignments`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `GET assignments debe ser OK — got ${res.status()}`).toBeTruthy();
    const data = await res.json();
    expect(Array.isArray(data), 'Assignments debe ser array').toBeTruthy();
    if (data.length > 0) {
      expect(data[0]).toHaveProperty('professionalId');
      expect(data[0]).toHaveProperty('scheduleOnly');
      expect(data[0]).toHaveProperty('role');
    }
  });

  test('ES-011: Owner can list schedule-only employees → array', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/employee-schedules/${companyId}/employees`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `GET employees debe ser OK — got ${res.status()}`).toBeTruthy();
    const data = await res.json();
    expect(Array.isArray(data), 'Employees debe ser array').toBeTruthy();
  });

  // ─── Non-existent company isolation ──────────────────────────────────────

  test('ES-020: Owner cannot access assignments of non-existent company → 403 or 404', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.get('/api/owner/employee-schedules/999999999/assignments', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([403, 404]).toContain(res.status());
  });
});
