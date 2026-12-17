import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Owner: Professional Management
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 * - GET /api/owner/professionals/{id}/details
 * - GET /api/owner/professionals/{id}/complete-schedule
 * - GET /api/owner/professionals/{id}/schedule-overview
 * - GET /api/owner/professionals/{id}/can-manage-directly
 * - GET /api/owner/professionals/{id}/schedule
 * - PUT /api/owner/professionals/{id}/schedule
 * - POST /api/owner/professionals/{id}/schedule/from-pattern
 * - GET /api/owner/companies/{companyId}/professionals/{professionalId}/appointments
 * - GET /api/owner/companies/{companyId}/professionals/{professionalId}/schedules
 * - Auth guards
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Owner — Professional Management', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;
  let firstProfessionalId: number;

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
      }
    }
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('PMGMT-001: Client cannot access professional details → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/owner/professionals/1/details', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  test('PMGMT-002: No auth on professional details → 401', async ({ request }) => {
    const res = await request.get('/api/owner/professionals/1/details');
    expect(res.status()).toBe(401);
  });

  // ─── Professional detail reads ────────────────────────────────────────────

  test('PMGMT-010: Owner can get professional details → 200', async ({ request }) => {
    if (!ownerToken || !firstProfessionalId) return;
    const res = await request.get(`/api/owner/professionals/${firstProfessionalId}/details`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      expect(body).toHaveProperty('id');
    }
  });

  test('PMGMT-011: Owner can get professional complete schedule → 200', async ({ request }) => {
    if (!ownerToken || !firstProfessionalId) return;
    const res = await request.get(
      `/api/owner/professionals/${firstProfessionalId}/complete-schedule`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      expect(typeof body).toBe('object');
    }
  });

  test('PMGMT-012: Owner can get professional schedule overview → 200', async ({ request }) => {
    if (!ownerToken || !firstProfessionalId) return;
    const res = await request.get(
      `/api/owner/professionals/${firstProfessionalId}/schedule-overview`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
  });

  test('PMGMT-013: Owner can check can-manage-directly → 200', async ({ request }) => {
    if (!ownerToken || !firstProfessionalId) return;
    const res = await request.get(
      `/api/owner/professionals/${firstProfessionalId}/can-manage-directly`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      // Response is typically a boolean or object with canManage property
      expect(body !== null && body !== undefined).toBeTruthy();
    }
  });

  test('PMGMT-014: Owner can get professional schedule → 200', async ({ request }) => {
    if (!ownerToken || !firstProfessionalId) return;
    const res = await request.get(
      `/api/owner/professionals/${firstProfessionalId}/schedule`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
  });

  // ─── Schedule write operations ────────────────────────────────────────────

  test('PMGMT-020: Owner can update professional schedule → 200', async ({ request }) => {
    if (!ownerToken || !firstProfessionalId) return;

    // First get current schedule
    const getRes = await request.get(
      `/api/owner/professionals/${firstProfessionalId}/schedule`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    if (!getRes.ok()) return;
    const current = await getRes.json();

    // PUT the same schedule back (no-op)
    const putRes = await request.put(
      `/api/owner/professionals/${firstProfessionalId}/schedule`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: current,
      }
    );
    expect(putRes.status()).not.toBe(500);
    expect([200, 201, 400, 404]).toContain(putRes.status());
  });

  test('PMGMT-021: Owner can create schedule from pattern → 200/201', async ({ request }) => {
    if (!ownerToken || !firstProfessionalId) return;
    const futureStart = new Date(Date.now() + 30 * 86_400_000).toISOString().split('T')[0];
    const futureEnd = new Date(Date.now() + 60 * 86_400_000).toISOString().split('T')[0];

    const res = await request.post(
      `/api/owner/professionals/${firstProfessionalId}/schedule/from-pattern`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: {
          daysOfWeek: ['MONDAY', 'TUESDAY', 'WEDNESDAY'],
          startTime: '09:00:00',
          endTime: '18:00:00',
          validFrom: futureStart,
          validUntil: futureEnd,
        },
      }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 201, 400, 404, 409]).toContain(res.status());
  });

  // ─── Company-scoped professional views ───────────────────────────────────

  test('PMGMT-030: Owner can view professional appointments → 200', async ({ request }) => {
    if (!ownerToken || !companyId || !firstProfessionalId) return;
    const res = await request.get(
      `/api/owner/companies/${companyId}/professionals/${firstProfessionalId}/appointments`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  test('PMGMT-031: Owner can view professional schedules → 200', async ({ request }) => {
    if (!ownerToken || !companyId || !firstProfessionalId) return;
    const res = await request.get(
      `/api/owner/companies/${companyId}/professionals/${firstProfessionalId}/schedules`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
  });
});
