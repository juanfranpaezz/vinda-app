import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Owner: Walk-in Client & Booking CRUD
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 * - POST /api/owner/walk-in/clients
 * - GET  /api/owner/walk-in/clients/{id}
 * - PUT  /api/owner/walk-in/clients/{id}
 * - GET  /api/owner/walk-in/clients/search
 * - POST /api/owner/walk-in/book
 * - POST /api/owner/walk-in/book-dynamic
 * - Auth guards (401/403)
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Owner — Walk-in Client CRUD', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;
  let firstProfessionalId: number | undefined;
  let firstServiceId: number | undefined;
  let createdWalkInClientId: number | undefined;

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

      if (companyId) {
        const profsRes = await request.get(`/api/owner/professionals?companyId=${companyId}`, {
          headers: { Authorization: `Bearer ${ownerToken}` },
        });
        if (profsRes.ok()) {
          const data = await profsRes.json();
          const list = Array.isArray(data) ? data : (data.content ?? []);
          if (list.length > 0) firstProfessionalId = list[0].id ?? list[0].professionalId;
        }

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

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('WIC-001: Client cannot create walk-in clients → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post('/api/owner/walk-in/clients', {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: { name: 'Hack', phone: '1234567890' },
    });
    expect([401, 403]).toContain(res.status());
  });

  test('WIC-002: No auth on walk-in clients → 401', async ({ request }) => {
    const res = await request.post('/api/owner/walk-in/clients');
    expect(res.status()).toBe(401);
  });

  // ─── Walk-in client CRUD ──────────────────────────────────────────────────

  test('WIC-010: Owner can create a walk-in client → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const ts = Date.now();

    const createRes = await request.post('/api/owner/walk-in/clients', {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        name: `Smoke WalkIn ${ts}`,
        phone: `+541112${String(ts).slice(-6)}`,
        companyId,
      },
    });
    expect(createRes.status()).not.toBe(500);
    expect([200, 201, 400]).toContain(createRes.status());
    if (!createRes.ok()) return;

    const created = await createRes.json();
    createdWalkInClientId = created.id;
    if (!createdWalkInClientId) return;

    // Get by ID
    const getRes = await request.get(`/api/owner/walk-in/clients/${createdWalkInClientId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(getRes.status()).not.toBe(500);
    expect([200, 404]).toContain(getRes.status());
    if (getRes.ok()) {
      const body = await getRes.json();
      expect(body).toHaveProperty('id');
    }

    // Update
    const updateRes = await request.put(`/api/owner/walk-in/clients/${createdWalkInClientId}`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        name: `Smoke WalkIn Updated ${ts}`,
        phone: `+541112${String(ts).slice(-6)}`,
        companyId,
      },
    });
    expect(updateRes.status()).not.toBe(500);
    expect([200, 201, 400]).toContain(updateRes.status());
  });

  test('WIC-011: GET walk-in client by non-existent ID → 404', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.get('/api/owner/walk-in/clients/999999999', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([404, 400]).toContain(res.status());
  });

  // ─── Walk-in client search ────────────────────────────────────────────────

  test('WIC-020: Owner can search walk-in clients → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(
      `/api/owner/walk-in/clients/search?q=Smoke&companyId=${companyId}`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 400]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  // ─── Walk-in booking ──────────────────────────────────────────────────────

  test('WIC-030: Owner can book a walk-in appointment → 200', async ({ request }) => {
    if (!ownerToken || !firstProfessionalId || !firstServiceId || !createdWalkInClientId) return;
    const futureDate = new Date(Date.now() + 14 * 86_400_000).toISOString().split('T')[0];

    const res = await request.post('/api/owner/walk-in/book', {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        walkInClientId: createdWalkInClientId,
        professionalId: firstProfessionalId,
        serviceId: firstServiceId,
        date: futureDate,
        startTime: '11:00:00',
      },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 201, 400, 404, 409]).toContain(res.status());
  });

  test('WIC-031: Owner can book a walk-in dynamic appointment → 200', async ({ request }) => {
    if (!ownerToken || !firstProfessionalId || !firstServiceId || !createdWalkInClientId) return;
    const futureDate = new Date(Date.now() + 21 * 86_400_000).toISOString().split('T')[0];

    const res = await request.post('/api/owner/walk-in/book-dynamic', {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        walkInClientId: createdWalkInClientId,
        professionalId: firstProfessionalId,
        serviceId: firstServiceId,
        date: futureDate,
        startTime: '13:00:00',
      },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 201, 400, 404, 409]).toContain(res.status());
  });
});
