import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Owner Planes & Fixed Classes (API)
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 * - owner-planes-fixedclasses.spec.ts: credit packages (owner + client endpoints),
 *   fixed class schedule sets, client enrollments
 * - client-credits-fixedclasses.spec.ts: client-side API for credits and fixed classes
 *
 * Note: UI-only tests (page load, modal opening via testId) are local-only.
 * These smoke tests verify API contracts only.
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Owner Credit Packages & Fixed Classes', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;
  let firstBranchId: number;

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
    }
  });

  // ─── Access control ───────────────────────────────────────────────────────

  test('PLN-001: GET /owner/credit-packages without auth → 401', async ({ request }) => {
    const res = await request.get('/api/owner/credit-packages');
    expect(res.status()).toBe(401);
  });

  test('PLN-002: Client cannot create credit packages → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post('/api/owner/credit-packages', {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        name: 'Smoke Client Attempt',
        totalCredits: 5,
        price: 5000,
        validityDays: 7,
        currency: 'ARS',
      },
    });
    expect([400, 403]).toContain(res.status());
  });

  test('PLN-003: GET /client/credits/my without auth → 401', async ({ request }) => {
    const res = await request.get('/api/client/credits/my');
    expect(res.status()).toBe(401);
  });

  // ─── Owner reads credit packages ──────────────────────────────────────────

  test('PLN-010: Owner can list credit packages → array', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.get('/api/owner/credit-packages', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `GET /owner/credit-packages debe ser OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body), 'Credit packages debe ser array').toBeTruthy();
  });

  test('PLN-011: Owner can list clients with packages → array', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.get('/api/owner/credit-packages/clients', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `GET /owner/credit-packages/clients debe ser OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body), 'Credit package clients debe ser array').toBeTruthy();
  });

  // ─── Owner fixed classes ──────────────────────────────────────────────────

  test('PLN-020: Owner can list fixed classes → array', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/fixed-classes?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `GET /owner/fixed-classes debe ser OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? []);
    expect(Array.isArray(list), 'Fixed classes debe ser array').toBeTruthy();
  });

  test('PLN-021: Owner can list fixed class schedule sets → array', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.get('/api/owner/fixed-classes/schedule-sets', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `GET /owner/fixed-classes/schedule-sets debe ser OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body), 'Schedule sets debe ser array').toBeTruthy();
  });

  // ─── Client reads ─────────────────────────────────────────────────────────

  test('PLN-030: Client can list available credit packages for company', async ({ request }) => {
    if (!clientToken || !companyId) return;
    const res = await request.get(`/api/client/credits/packages/${companyId}`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.ok(), `GET /client/credits/packages deve ser OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body), 'Client packages debe ser array').toBeTruthy();
  });

  test('PLN-031: Client can list own credits → array', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/client/credits/my', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.ok(), `GET /client/credits/my debe ser OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body), 'Client credits debe ser array').toBeTruthy();
  });

  test('PLN-032: Client can check credits can-pay for service', async ({ request }) => {
    if (!clientToken || !companyId || !firstBranchId) return;

    // Get first service
    let serviceId: number | undefined;
    const servicesRes = await request.get(`/api/branches/${firstBranchId}/services`);
    if (servicesRes.ok()) {
      const services = await servicesRes.json();
      if (Array.isArray(services) && services.length > 0) serviceId = services[0].id;
    }
    if (!serviceId) return;

    const res = await request.get(`/api/client/credits/can-pay/${companyId}/${serviceId}`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.ok(), `GET /client/credits/can-pay debe ser OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(typeof body).toBe('boolean');
  });

  test('PLN-033: Client can list available fixed classes for company', async ({ request }) => {
    if (!clientToken || !companyId) return;
    const res = await request.get(`/api/client/fixed-classes/available/${companyId}`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.ok(), `GET /client/fixed-classes/available debe ser OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body), 'Available fixed classes debe ser array').toBeTruthy();
  });

  test('PLN-034: Client can list own fixed class enrollments → array', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/client/fixed-classes/my', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.ok(), `GET /client/fixed-classes/my debe ser OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body), 'Client fixed class enrollments debe ser array').toBeTruthy();
  });
});
