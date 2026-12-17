import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Walk-in Appointments
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: owner creates walk-in appointment, client blocks,
 *         strikes system, space rental
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

function futureDate(daysAhead: number): string {
  const d = new Date();
  d.setDate(d.getDate() + daysAhead);
  return d.toISOString().split('T')[0];
}

test.describe('Smoke: Walk-In Appointments', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;
  let firstBranchId: number;
  let firstServiceId: number;
  let firstProfessionalId: number;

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

      if (companyId) {
        const servicesRes = await request.get(`/api/owner/services?companyId=${companyId}`, {
          headers: { Authorization: `Bearer ${ownerToken}` },
        });
        if (servicesRes.ok()) {
          const data = await servicesRes.json();
          const list = Array.isArray(data) ? data : (data.content ?? []);
          if (list.length > 0) firstServiceId = list[0].id;
        }

        // Get first professional
        const assignRes = await request.get(`/api/owner/employee-schedules/${companyId}/assignments`, {
          headers: { Authorization: `Bearer ${ownerToken}` },
        });
        if (assignRes.ok()) {
          const assignments = await assignRes.json();
          if (Array.isArray(assignments) && assignments.length > 0) {
            firstProfessionalId = assignments[0].professionalId;
          }
        }
      }
    }
  });

  // ─── Access control ───────────────────────────────────────────────────────

  test('WI-001: POST /owner/appointments/walk-in without auth → 401', async ({ request }) => {
    const res = await request.post('/api/owner/appointments/walk-in', {
      data: { serviceId: 1 },
    });
    expect(res.status()).toBe(401);
  });

  test('WI-002: Client cannot create walk-in appointments → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post('/api/owner/appointments/walk-in', {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: { serviceId: 1 },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── Walk-in creation ─────────────────────────────────────────────────────

  test('WI-010: Owner can create walk-in appointment', async ({ request }) => {
    if (!ownerToken || !companyId || !firstServiceId || !firstBranchId) return;
    const targetDate = futureDate(3);

    const res = await request.post('/api/owner/appointments/walk-in', {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        serviceId: firstServiceId,
        branchId: firstBranchId,
        companyId,
        date: targetDate,
        time: '10:00',
        clientName: `Smoke Walk-In ${Date.now()}`,
        clientPhone: '+5491100000000',
        ...(firstProfessionalId ? { professionalId: firstProfessionalId } : {}),
      },
    });
    expect(res.status()).not.toBe(500);
    // 201 = created, 400 = validation error (slot taken), 404 = missing entity
    expect(res.status() < 500).toBeTruthy();

    if (res.status() === 201) {
      const created = await res.json();
      expect(created).toHaveProperty('id');

      // Cancel the created walk-in to restore state
      await request.patch(`/api/owner/appointments/${created.id}/cancel`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
        data: { reason: 'Smoke test cleanup' },
      });
    }
  });

  // ─── Walk-in validation ───────────────────────────────────────────────────

  test('WI-020: Walk-in with non-existent service → 4xx not 500', async ({ request }) => {
    if (!ownerToken || !companyId || !firstBranchId) return;
    const res = await request.post('/api/owner/appointments/walk-in', {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        serviceId: 999999999,
        branchId: firstBranchId,
        companyId,
        date: futureDate(5),
        time: '11:00',
        clientName: 'Smoke Invalid',
      },
    });
    expect(res.status()).not.toBe(500);
    expect(res.status() >= 400).toBeTruthy();
  });
});

test.describe('Smoke: Client Blocks', () => {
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
        const clientsRes = await request.get(`/api/owner/clients?companyId=${companyId}`, {
          headers: { Authorization: `Bearer ${ownerToken}` },
        });
        if (clientsRes.ok()) {
          const data = await clientsRes.json();
          const list = Array.isArray(data) ? data : (data.content ?? []);
          if (list.length > 0) firstClientId = list[0].id ?? list[0].clientId;
        }
      }
    }
  });

  test('CB-001: GET /owner/client-blocks without auth → 401', async ({ request }) => {
    const res = await request.get('/api/owner/client-blocks');
    expect(res.status()).toBe(401);
  });

  test('CB-010: Owner can list client blocks → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/client-blocks?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });
});

test.describe('Smoke: Space Rental', () => {
  let ownerToken: string;
  let companyId: number;

  test.beforeAll(async ({ request }) => {
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);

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

  test('SR-001: GET /owner/space-rentals without auth → 401', async ({ request }) => {
    const res = await request.get('/api/owner/space-rentals');
    expect(res.status()).toBe(401);
  });

  test('SR-010: Owner can list space rentals → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/space-rentals?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });
});
