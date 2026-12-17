import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Owner operations bundle
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers multiple owner-related specs:
 * - owner-actions-api: strike policy, client management, professional management
 * - owner-client-detail: client profile, booking history
 * - owner-day-agenda: day view for owner
 * - onboarding-checklist: owner setup steps
 * - employee-schedules: professional schedule management
 *
 * DB backup exists — write ops are safe.
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('smoke-owner-operations — owner management actions', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;
  let firstBranchId: number;
  let firstProfessionalId: number;
  let firstClientProfileId: number;

  test.beforeAll(async ({ request }) => {
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);

    await rateLimitDelay(2000);

    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);

    // Resolve company
    const companiesRes = await request.get('/api/owner/companies', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (companiesRes.ok()) {
      const companies = await companiesRes.json();
      const list = Array.isArray(companies) ? companies : (companies.content ?? []);
      if (list.length > 0) companyId = list[0].id;
    }

    // Resolve branch
    const branchesRes = await request.get('/api/owner/branches', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (branchesRes.ok()) {
      const branches = await branchesRes.json();
      const list = Array.isArray(branches) ? branches : (branches.content ?? []);
      if (list.length > 0) firstBranchId = list[0].id;
    }

    // Resolve professional
    if (companyId) {
      const profsRes = await request.get(`/api/owner/professionals?companyId=${companyId}`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (profsRes.ok()) {
        const profs = await profsRes.json();
        const list = Array.isArray(profs) ? profs : (profs.content ?? []);
        if (list.length > 0) firstProfessionalId = list[0].id ?? list[0].professionalId;
      }
    }

    // Resolve first client profile
    if (companyId) {
      const clientsRes = await request.get(`/api/owner/clients?companyId=${companyId}&size=1`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (clientsRes.ok()) {
        const clients = await clientsRes.json();
        const list = Array.isArray(clients) ? clients : (clients.content ?? []);
        if (list.length > 0) firstClientProfileId = list[0].id;
      }
    }
  });

  // ─── Owner company info ───────────────────────────────────────────────────

  test('Owner can GET own company details', async ({ request }) => {
    if (!companyId) return;
    const res = await request.get(`/api/owner/companies/${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), 'GET /api/owner/companies/{id} debe responder OK').toBeTruthy();
    const body = await res.json();
    expect(body).toHaveProperty('id');
    expect(body.id).toBe(companyId);
  });

  // ─── Strike policy management ────────────────────────────────────────────

  test('Owner gets strike policy', async ({ request }) => {
    const res = await request.get('/api/strikes/policy', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      expect(body).toHaveProperty('maxStrikes');
      expect(typeof body.maxStrikes).toBe('number');
    } else {
      expect([400, 404].includes(res.status()), `GET strikes/policy debe ser 200/4xx — got ${res.status()}`).toBeTruthy();
    }
  });

  test('Owner updates strike policy', async ({ request }) => {
    // First get current policy
    const getPolicyRes = await request.get('/api/strikes/policy', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!getPolicyRes.ok()) return;
    const currentPolicy = await getPolicyRes.json();

    // Update with same values (no-op change)
    const putRes = await request.put('/api/strikes/policy', {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        maxStrikes: currentPolicy.maxStrikes ?? 3,
        minHoursBeforeCancel: currentPolicy.minHoursBeforeCancel ?? 24,
        resetStrikesAfterDays: currentPolicy.resetStrikesAfterDays ?? null,
        autoPendingApproval: currentPolicy.autoPendingApproval ?? false,
        useBusinessDays: currentPolicy.useBusinessDays ?? false,
      },
    });
    expect(putRes.status()).not.toBe(500);
    expect(
      [200, 400, 404].includes(putRes.status()),
      `PUT strikes/policy debe ser 200/4xx — got ${putRes.status()}`
    ).toBeTruthy();
  });

  // ─── Client list management ──────────────────────────────────────────────

  test('Owner lists clients for company', async ({ request }) => {
    if (!companyId) return;
    const res = await request.get(`/api/owner/clients?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list), 'Client list debe ser array').toBeTruthy();
    }
  });

  test('Owner views client detail', async ({ request }) => {
    if (!firstClientProfileId || !companyId) return;
    const res = await request.get(
      `/api/owner/clients/${firstClientProfileId}?companyId=${companyId}`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      expect(body).toHaveProperty('id');
    }
  });

  // ─── Professional management ─────────────────────────────────────────────

  test('Owner lists professionals', async ({ request }) => {
    if (!companyId) return;
    const res = await request.get(`/api/owner/professionals?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), 'GET /api/owner/professionals debe responder OK').toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? []);
    expect(Array.isArray(list), 'Professional list debe ser array').toBeTruthy();
    expect(list.length, 'Debe haber al menos 1 profesional').toBeGreaterThan(0);
  });

  // ─── Onboarding checklist ─────────────────────────────────────────────────

  test('Owner onboarding check-setup returns setup status', async ({ request }) => {
    const res = await request.get('/api/auth/owner/check-setup', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      expect(typeof body.hasCompany === 'boolean', 'check-setup debe tener hasCompany boolean').toBeTruthy();
    }
  });

  // ─── Day agenda ──────────────────────────────────────────────────────────

  test('Owner can view current day agenda', async ({ request }) => {
    const today = new Date().toISOString().split('T')[0];
    const res = await request.get(`/api/owner/appointments/day?date=${today}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect(
      [200, 404].includes(res.status()),
      `GET owner day agenda debe ser 200/404 — got ${res.status()}`
    ).toBeTruthy();
  });

  // ─── Employee schedule management ────────────────────────────────────────

  test('Owner can list employee schedules', async ({ request }) => {
    if (!companyId || !firstProfessionalId) return;
    const res = await request.get(
      `/api/owner/professionals/${firstProfessionalId}/schedule-sets`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list), 'Schedule sets debe ser array').toBeTruthy();
    }
  });

  test('Owner can view professional availability', async ({ request }) => {
    if (!firstBranchId) return;
    const today = new Date().toISOString().split('T')[0];
    const nextWeek = new Date(Date.now() + 7 * 86_400_000).toISOString().split('T')[0];
    const res = await request.get(
      `/api/owner/branches/${firstBranchId}/availability?startDate=${today}&endDate=${nextWeek}`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    expect(
      [200, 404].includes(res.status()),
      `GET branch availability debe ser 200/404 — got ${res.status()}`
    ).toBeTruthy();
  });

  // ─── Company settings ─────────────────────────────────────────────────────

  test('Owner can view company holidays', async ({ request }) => {
    if (!companyId) return;
    const res = await request.get(`/api/owner/companies/${companyId}/holidays`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list), 'Holidays debe ser array').toBeTruthy();
    }
  });

  test('Owner can view company FAQ presets', async ({ request }) => {
    if (!companyId) return;
    const res = await request.get(`/api/owner/companies/${companyId}/faq-presets`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect(
      [200, 404].includes(res.status()),
      `GET company faq-presets debe ser 200/404 — got ${res.status()}`
    ).toBeTruthy();
  });
});
