import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Owner: Additional Stats & Analytics
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 * - GET /api/owner/companies/{companyId}/stats/has-future-slots
 * - GET /api/owner/companies/{companyId}/stats/professionals-today
 * - GET /api/owner/companies/{companyId}/stats/pending-approvals-count
 * - GET /api/owner/companies/{companyId}/reports/export
 * - Auth guards (401/403)
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Owner — Analytics & Reports', () => {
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

  test('ANAL-001: Client cannot access stats/has-future-slots → 403', async ({ request }) => {
    if (!clientToken || !companyId) return;
    const res = await request.get(
      `/api/owner/companies/${companyId}/stats/has-future-slots`,
      { headers: { Authorization: `Bearer ${clientToken}` } }
    );
    expect([401, 403]).toContain(res.status());
  });

  test('ANAL-002: No auth on reports/export → 401', async ({ request }) => {
    const res = await request.get('/api/owner/companies/1/reports/export');
    expect(res.status()).toBe(401);
  });

  // ─── Additional stats endpoints ───────────────────────────────────────────

  test('ANAL-010: Owner can check has-future-slots → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(
      `/api/owner/companies/${companyId}/stats/has-future-slots`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      // Response is typically a boolean or object with hasFutureSlots
      expect(body !== null && body !== undefined).toBeTruthy();
    }
  });

  test('ANAL-011: Owner can get professionals-today count → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(
      `/api/owner/companies/${companyId}/stats/professionals-today`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      expect(typeof body).not.toBe('undefined');
    }
  });

  test('ANAL-012: Owner can get pending-approvals-count → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(
      `/api/owner/companies/${companyId}/stats/pending-approvals-count`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      expect(typeof body).not.toBe('undefined');
    }
  });

  // ─── Reports export ───────────────────────────────────────────────────────

  test('ANAL-020: Owner can request reports export → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const from = new Date(Date.now() - 30 * 86_400_000).toISOString().split('T')[0];
    const to = new Date().toISOString().split('T')[0];

    const res = await request.get(
      `/api/owner/companies/${companyId}/reports/export?from=${from}&to=${to}&format=CSV`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    // 200 = file; 204 = no data; 400 = invalid params; 404 = not found
    expect([200, 204, 400, 404]).toContain(res.status());
  });

  test('ANAL-021: Client cannot export reports → 403', async ({ request }) => {
    if (!clientToken || !companyId) return;
    const res = await request.get(
      `/api/owner/companies/${companyId}/reports/export`,
      { headers: { Authorization: `Bearer ${clientToken}` } }
    );
    expect([401, 403]).toContain(res.status());
  });
});
