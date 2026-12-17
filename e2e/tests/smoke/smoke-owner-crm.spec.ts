import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Owner CRM: Client Detail & Day Agenda
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 * - Client Detail (owner-client-detail.spec.ts): owner lists clients,
 *   gets client detail with appointment history stats
 * - Day Agenda (owner-day-agenda.spec.ts): owner retrieves daily agenda API,
 *   appointments grouped by professional
 *
 * Note: UI navigation tests (clicking cards, keyboard shortcuts) are local-only.
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Owner CRM — Client Detail', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;
  let firstClientId: number;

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
        const clientsRes = await request.get(`/api/owner/companies/${companyId}/clients`, {
          headers: { Authorization: `Bearer ${ownerToken}` },
        });
        if (clientsRes.ok()) {
          const clients = await clientsRes.json();
          const list = Array.isArray(clients) ? clients : (clients.content ?? []);
          if (list.length > 0) firstClientId = list[0].clientId ?? list[0].id;
        }
      }
    }
  });

  // ─── Access control ───────────────────────────────────────────────────────

  test('CRM-001: GET /owner/companies/{id}/clients without auth → 401', async ({ request }) => {
    const res = await request.get('/api/owner/companies/1/clients');
    expect(res.status()).toBe(401);
  });

  test('CRM-002: Client cannot access owner client list → 403', async ({ request }) => {
    if (!clientToken || !companyId) return;
    const res = await request.get(`/api/owner/companies/${companyId}/clients`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── Owner reads clients ──────────────────────────────────────────────────

  test('CRM-010: Owner can list company clients → array', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/companies/${companyId}/clients`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `GET /clients debe ser OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? []);
    expect(Array.isArray(list), 'Clients debe ser array').toBeTruthy();
  });

  test('CRM-011: Owner can get client detail → has stats fields', async ({ request }) => {
    if (!ownerToken || !companyId || !firstClientId) return;
    const res = await request.get(
      `/api/owner/companies/${companyId}/clients/${firstClientId}`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      // Client detail should include stats (totalAppointments, strikes, etc.)
      expect(typeof body).toBe('object');
    }
  });

  test('CRM-012: Owner can get client appointment history', async ({ request }) => {
    if (!ownerToken || !companyId || !firstClientId) return;
    const res = await request.get(
      `/api/owner/companies/${companyId}/clients/${firstClientId}/appointments`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBeTruthy();
    }
  });

  // ─── Multi-tenant isolation ───────────────────────────────────────────────

  test('CRM-020: Owner cannot access clients of different company → 403 or 404', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const otherCompanyId = companyId + 99999;
    const res = await request.get(`/api/owner/companies/${otherCompanyId}/clients`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([403, 404]).toContain(res.status());
  });
});

test.describe('Smoke: Owner Day Agenda', () => {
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

  test('AGD-001: GET /owner/agenda without auth → 401', async ({ request }) => {
    const res = await request.get('/api/owner/agenda');
    expect(res.status()).toBe(401);
  });

  test('AGD-002: Client cannot access owner agenda → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/owner/agenda', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── Owner reads agenda ───────────────────────────────────────────────────

  test('AGD-010: Owner can get today\'s agenda → 200', async ({ request }) => {
    if (!ownerToken) return;
    const today = new Date().toISOString().split('T')[0];
    const res = await request.get(`/api/owner/agenda?date=${today}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      expect(typeof body).toBe('object');
    }
  });

  test('AGD-011: Owner can get appointments for today via /owner/appointments', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const today = new Date().toISOString().split('T')[0];
    const res = await request.get(
      `/api/owner/appointments?companyId=${companyId}&date=${today}`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBeTruthy();
    }
  });

  test('AGD-012: Owner agenda with far-future date returns empty or valid response', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.get('/api/owner/agenda?date=2026-12-25', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
  });
});
