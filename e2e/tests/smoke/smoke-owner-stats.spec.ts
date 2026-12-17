import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Owner stats API
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: GET /api/owner/companies/{id}/stats/*
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('smoke-owner-stats — /api/owner/companies/{id}/stats', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;

  test.beforeAll(async ({ request }) => {
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);
    if (!ownerToken) return;

    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);

    const companiesRes = await request.get('/api/owner/companies', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (companiesRes.ok()) {
      const companies = await companiesRes.json();
      const list = Array.isArray(companies) ? companies : (companies.content ?? []);
      if (list.length > 0) companyId = list[0].id;
    }
  });

  test('GET summary — 200 with required numeric fields', async ({ request }) => {
    if (!companyId) return;
    const res = await request.get(
      `/api/owner/companies/${companyId}/stats/summary?period=THIS_MONTH`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.ok(), `GET stats/summary debe responder OK — ${await res.text()}`).toBeTruthy();
    const body = await res.json();
    expect(body).toHaveProperty('completedCount');
    expect(body).toHaveProperty('cancelledCount');
    expect(body).toHaveProperty('totalScheduled');
    expect(body).toHaveProperty('completionRate');
    expect(body).toHaveProperty('uniqueClients');
  });

  test('GET appointments-over-time — returns array with date/count items', async ({ request }) => {
    if (!companyId) return;
    const res = await request.get(
      `/api/owner/companies/${companyId}/stats/appointments-over-time?period=THIS_WEEK`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.ok(), `GET stats/appointments-over-time debe responder OK — ${await res.text()}`).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body), 'appointments-over-time debe ser array').toBeTruthy();
    if (body.length > 0) {
      expect(body[0]).toHaveProperty('date');
      expect(body[0]).toHaveProperty('count');
    }
  });

  test('GET top-services — returns array', async ({ request }) => {
    if (!companyId) return;
    const res = await request.get(
      `/api/owner/companies/${companyId}/stats/top-services?period=THIS_MONTH&limit=3`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.ok(), `GET stats/top-services debe responder OK — ${await res.text()}`).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body), 'top-services debe ser array').toBeTruthy();
  });

  test('GET professional-performance — returns array', async ({ request }) => {
    if (!companyId) return;
    const res = await request.get(
      `/api/owner/companies/${companyId}/stats/professional-performance?period=LAST_3_MONTHS`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.ok(), `GET stats/professional-performance debe responder OK — ${await res.text()}`).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body), 'professional-performance debe ser array').toBeTruthy();
  });

  test('Summary with period=TODAY → 200', async ({ request }) => {
    if (!companyId) return;
    const res = await request.get(
      `/api/owner/companies/${companyId}/stats/summary?period=TODAY`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.ok(), 'period=TODAY debe responder OK').toBeTruthy();
  });

  test('Summary with period=LAST_3_MONTHS → 200', async ({ request }) => {
    if (!companyId) return;
    const res = await request.get(
      `/api/owner/companies/${companyId}/stats/summary?period=LAST_3_MONTHS`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.ok(), 'period=LAST_3_MONTHS debe responder OK').toBeTruthy();
  });

  test('Client token on stats → 403', async ({ request }) => {
    if (!companyId || !clientToken) return;
    const res = await request.get(`/api/owner/companies/${companyId}/stats/summary`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  test('No token on stats → 401', async ({ request }) => {
    if (!companyId) return;
    const res = await request.get(`/api/owner/companies/${companyId}/stats/summary`);
    expect(res.status()).toBe(401);
  });

  test('Stats for non-existent company → 403 or 404 (not 500)', async ({ request }) => {
    const res = await request.get('/api/owner/companies/999999999/stats/summary', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([400, 403, 404]).toContain(res.status());
  });
});
