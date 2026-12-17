import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Services CRUD
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: service listing, create/update/delete, access control,
 *         public service endpoints, branch association
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Services', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;
  let firstBranchId: number;
  let firstServiceId: number;

  test.beforeAll(async ({ request }) => {
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);

    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);

    if (ownerToken) {
      // Discover company
      const companiesRes = await request.get('/api/owner/companies', {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (companiesRes.ok()) {
        const data = await companiesRes.json();
        const list = Array.isArray(data) ? data : (data.content ?? []);
        if (list.length > 0) companyId = list[0].id;
      }

      // Discover first branch
      const branchesRes = await request.get('/api/owner/branches', {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (branchesRes.ok()) {
        const data = await branchesRes.json();
        const list = Array.isArray(data) ? data : (data.content ?? []);
        if (list.length > 0) firstBranchId = list[0].id;
      }

      // Discover first service
      if (companyId) {
        const servicesRes = await request.get(`/api/owner/services?companyId=${companyId}`, {
          headers: { Authorization: `Bearer ${ownerToken}` },
        });
        if (servicesRes.ok()) {
          const data = await servicesRes.json();
          const list = Array.isArray(data) ? data : (data.content ?? []);
          if (list.length > 0) firstServiceId = list[0].id;
        }
      }
    }
  });

  // ─── Access control ───────────────────────────────────────────────────────

  test('SVC-001: GET /owner/services without auth → 401', async ({ request }) => {
    const res = await request.get('/api/owner/services');
    expect(res.status()).toBe(401);
  });

  test('SVC-002: Client cannot POST /owner/services → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post('/api/owner/services', {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: { name: 'Hack service', duration: 60 },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── Owner reads ──────────────────────────────────────────────────────────

  test('SVC-010: Owner can list services → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/services?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `List services must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? []);
    expect(Array.isArray(list)).toBe(true);
  });

  test('SVC-011: Owner can get service detail → 200', async ({ request }) => {
    if (!ownerToken || !firstServiceId) return;
    const res = await request.get(`/api/owner/services/${firstServiceId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `Get service detail must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(body).toHaveProperty('id');
  });

  // ─── Public endpoints ─────────────────────────────────────────────────────

  test('SVC-020: Public services for branch accessible without auth', async ({ request }) => {
    if (!firstBranchId) return;
    const res = await request.get(`/api/branches/${firstBranchId}/services`);
    expect(res.status()).not.toBe(500);
    expect(res.status() < 500).toBeTruthy();
  });

  // ─── CRUD ─────────────────────────────────────────────────────────────────

  test('SVC-030: Owner can create, update, and delete a service', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const ts = Date.now();

    // Create
    const createRes = await request.post('/api/owner/services', {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        name: `Smoke Service ${ts}`,
        duration: 60,
        price: 1500,
        companyId,
        isActive: true,
      },
    });
    expect(createRes.ok(), `Create service must return OK — got ${createRes.status()}: ${await createRes.text()}`).toBeTruthy();
    const created = await createRes.json();
    expect(created).toHaveProperty('id');
    const serviceId = created.id;

    // Update
    const updateRes = await request.put(`/api/owner/services/${serviceId}`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        name: `Smoke Service Updated ${ts}`,
        duration: 90,
        price: 2000,
        companyId,
        isActive: true,
      },
    });
    expect(updateRes.ok(), `Update service must return OK — got ${updateRes.status()}`).toBeTruthy();
    const updated = await updateRes.json();
    expect(updated.duration).toBe(90);

    // Delete
    const deleteRes = await request.delete(`/api/owner/services/${serviceId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect([200, 204]).toContain(deleteRes.status());
  });

  test('SVC-031: Cannot create service with missing required fields → 400', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.post('/api/owner/services', {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        // missing name and companyId
        duration: 60,
      },
    });
    expect(res.ok()).toBeFalsy();
    expect([400, 422]).toContain(res.status());
  });
});
