/**
 * Owner stats API — GET /api/owner/companies/{companyId}/stats/*
 * Proyecto Playwright `api` (--project=api).
 */
import { test, expect } from '@playwright/test';
import {
  loginViaRequest,
  ensureOwnerCompany,
  OWNER_CREDENTIALS,
  TEST_CREDENTIALS,
} from '../helpers/auth';

const API_BASE = process.env.E2E_API_URL ?? 'http://127.0.0.1:8080/api';

test.describe('owner-stats-api — /owner/companies/{id}/stats', () => {
  let backendUp = false;
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;

  test.beforeAll(async ({ request }) => {
    try {
      const r = await request.get(`${API_BASE}/public/companies`, { timeout: 8000 });
      backendUp = r.ok();
    } catch {
      backendUp = false;
    }
    if (!backendUp) return;

    const ownerLogin = await loginViaRequest(
      request,
      OWNER_CREDENTIALS.email,
      OWNER_CREDENTIALS.password
    );
    ownerToken = ownerLogin.token;
    const newTok = await ensureOwnerCompany(request, ownerToken);
    if (newTok) ownerToken = newTok;

    const companiesRes = await request.get(`${API_BASE}/owner/companies`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!companiesRes.ok()) return;
    const companies = await companiesRes.json();
    const list = Array.isArray(companies) ? companies : companies.content ?? [];
    if (list.length > 0) companyId = list[0].id;

    const cl = await loginViaRequest(
      request,
      TEST_CREDENTIALS.email,
      TEST_CREDENTIALS.password
    );
    clientToken = cl.token;
  });

  test.beforeEach(() => {
    test.skip(!backendUp, 'Backend no disponible');
    test.skip(!companyId, 'Owner sin empresa (seed / complete-setup)');
  });

  test('GET summary — 200 y campos numéricos', async ({ request }) => {
    const res = await request.get(
      `${API_BASE}/owner/companies/${companyId}/stats/summary?period=THIS_MONTH`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.ok(), await res.text()).toBeTruthy();
    const body = await res.json();
    expect(body).toHaveProperty('completedCount');
    expect(body).toHaveProperty('cancelledCount');
    expect(body).toHaveProperty('totalScheduled');
    expect(body).toHaveProperty('completionRate');
    expect(body).toHaveProperty('uniqueClients');
  });

  test('GET appointments-over-time — array', async ({ request }) => {
    const res = await request.get(
      `${API_BASE}/owner/companies/${companyId}/stats/appointments-over-time?period=THIS_WEEK`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.ok(), await res.text()).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body)).toBeTruthy();
    if (body.length > 0) {
      expect(body[0]).toHaveProperty('date');
      expect(body[0]).toHaveProperty('count');
    }
  });

  test('GET top-services — array', async ({ request }) => {
    const res = await request.get(
      `${API_BASE}/owner/companies/${companyId}/stats/top-services?period=THIS_MONTH&limit=3`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.ok(), await res.text()).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body)).toBeTruthy();
  });

  test('GET professional-performance — array', async ({ request }) => {
    const res = await request.get(
      `${API_BASE}/owner/companies/${companyId}/stats/professional-performance?period=LAST_3_MONTHS`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.ok(), await res.text()).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body)).toBeTruthy();
  });

  test('cliente — stats debe ser 403', async ({ request }) => {
    test.skip(!clientToken, 'Sin token cliente');
    const res = await request.get(`${API_BASE}/owner/companies/${companyId}/stats/summary`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([403, 401]).toContain(res.status());
  });
});
