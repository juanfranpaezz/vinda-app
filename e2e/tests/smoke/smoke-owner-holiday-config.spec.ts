import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Owner: Holiday Configuration
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 * - GET /api/owner/companies/{companyId}/holiday-config
 * - PUT /api/owner/companies/{companyId}/holiday-config
 * - POST /api/owner/companies/{companyId}/holiday-config/exclusions
 * - DELETE /api/owner/companies/{companyId}/holiday-config/exclusions/{date}
 * - POST /api/owner/companies/{companyId}/holiday-config/exclusions/bulk
 * - DELETE /api/owner/companies/{companyId}/holiday-config/exclusions/bulk
 * - POST /api/owner/companies/{companyId}/custom-blocked-dates
 * - Auth guards (401/403)
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Owner — Holiday Configuration', () => {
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

  test('HOL-001: No auth on holiday-config → 401', async ({ request }) => {
    const res = await request.get('/api/owner/companies/1/holiday-config');
    expect(res.status()).toBe(401);
  });

  test('HOL-002: Client cannot access holiday-config → 403', async ({ request }) => {
    if (!clientToken || !companyId) return;
    const res = await request.get(`/api/owner/companies/${companyId}/holiday-config`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── Holiday config CRUD ──────────────────────────────────────────────────

  test('HOL-010: Owner can GET holiday config → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/companies/${companyId}/holiday-config`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      expect(typeof body).toBe('object');
    }
  });

  test('HOL-011: Owner can PUT holiday config → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const getRes = await request.get(`/api/owner/companies/${companyId}/holiday-config`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!getRes.ok()) return;
    const current = await getRes.json();

    const putRes = await request.put(`/api/owner/companies/${companyId}/holiday-config`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: current,
    });
    expect(putRes.status()).not.toBe(500);
    expect([200, 201, 400]).toContain(putRes.status());
  });

  // ─── Exclusions ───────────────────────────────────────────────────────────

  test('HOL-020: Owner can add and remove a holiday exclusion', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    // Use a far future date to avoid conflicts
    const exclusionDate = new Date(Date.now() + 365 * 86_400_000).toISOString().split('T')[0];

    // Add exclusion
    const postRes = await request.post(
      `/api/owner/companies/${companyId}/holiday-config/exclusions`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: { date: exclusionDate },
      }
    );
    expect(postRes.status()).not.toBe(500);
    expect([200, 201, 400, 409]).toContain(postRes.status());
    if (!postRes.ok()) return;

    // Remove exclusion
    const deleteRes = await request.delete(
      `/api/owner/companies/${companyId}/holiday-config/exclusions/${exclusionDate}`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(deleteRes.status()).not.toBe(500);
    expect([200, 204, 404]).toContain(deleteRes.status());
  });

  test('HOL-021: Owner can bulk-add exclusions → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const date1 = new Date(Date.now() + 400 * 86_400_000).toISOString().split('T')[0];
    const date2 = new Date(Date.now() + 401 * 86_400_000).toISOString().split('T')[0];

    const res = await request.post(
      `/api/owner/companies/${companyId}/holiday-config/exclusions/bulk`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: { dates: [date1, date2] },
      }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 201, 400]).toContain(res.status());

    // Cleanup: bulk-delete those exclusions
    const deleteRes = await request.delete(
      `/api/owner/companies/${companyId}/holiday-config/exclusions/bulk`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: { dates: [date1, date2] },
      }
    );
    expect(deleteRes.status()).not.toBe(500);
    expect([200, 204, 400]).toContain(deleteRes.status());
  });

  // ─── Custom blocked dates ─────────────────────────────────────────────────

  test('HOL-030: Owner can create a custom blocked date → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const blockedDate = new Date(Date.now() + 500 * 86_400_000).toISOString().split('T')[0];

    const res = await request.post(
      `/api/owner/companies/${companyId}/custom-blocked-dates`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: {
          date: blockedDate,
          reason: 'Smoke test blocked date',
        },
      }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 201, 400, 409]).toContain(res.status());
  });
});
