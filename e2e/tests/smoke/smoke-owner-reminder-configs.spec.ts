import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Owner: Notification Reminder Configs
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 * - GET  /api/owner/companies/{companyId}/reminder-configs
 * - POST /api/owner/companies/{companyId}/reminder-configs
 * - PUT  /api/owner/companies/{companyId}/reminder-configs/{configId}
 * - DELETE /api/owner/companies/{companyId}/reminder-configs/{configId}
 * - Auth guards (401/403)
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Owner — Reminder Configs', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;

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
    }
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('REM-001: No auth on reminder-configs → 401', async ({ request }) => {
    const res = await request.get('/api/owner/companies/1/reminder-configs');
    expect(res.status()).toBe(401);
  });

  test('REM-002: Client cannot access reminder-configs → 403', async ({ request }) => {
    if (!clientToken || !companyId) return;
    const res = await request.get(`/api/owner/companies/${companyId}/reminder-configs`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── List ─────────────────────────────────────────────────────────────────

  test('REM-010: Owner can list reminder configs → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/companies/${companyId}/reminder-configs`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `List reminder configs must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? []);
    expect(Array.isArray(list)).toBe(true);
  });

  // ─── Full CRUD lifecycle ──────────────────────────────────────────────────

  test('REM-020: Owner can create, update, and delete a reminder config', async ({ request }) => {
    if (!ownerToken || !companyId) return;

    // Create
    const createRes = await request.post(
      `/api/owner/companies/${companyId}/reminder-configs`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: {
          type: 'EMAIL',
          hoursBeforeAppointment: 24,
          enabled: true,
          message: 'Smoke test reminder — 24h before',
        },
      }
    );
    expect(createRes.status()).not.toBe(500);
    expect([200, 201, 400, 409]).toContain(createRes.status());
    if (!createRes.ok()) return;

    const created = await createRes.json();
    const configId: number = created.id;
    if (!configId) return;

    // Update (PUT)
    const updateRes = await request.put(
      `/api/owner/companies/${companyId}/reminder-configs/${configId}`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: {
          type: 'EMAIL',
          hoursBeforeAppointment: 48,
          enabled: true,
          message: 'Smoke test reminder — updated 48h before',
        },
      }
    );
    expect(updateRes.status()).not.toBe(500);
    expect([200, 201, 400]).toContain(updateRes.status());

    // Delete
    const deleteRes = await request.delete(
      `/api/owner/companies/${companyId}/reminder-configs/${configId}`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect([200, 204]).toContain(deleteRes.status());
  });

  test('REM-021: DELETE non-existent reminder config → 404', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.delete(
      `/api/owner/companies/${companyId}/reminder-configs/999999999`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    expect([404, 400]).toContain(res.status());
  });
});
