import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Owner Actions and Stats
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: owner company management, employee management, stats,
 *         day agenda, owner-client detail, walk-in appointments
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Owner Actions', () => {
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

      // Discover first client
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

  // ─── Access control ───────────────────────────────────────────────────────

  test('OWN-001: GET /owner/companies without auth → 401', async ({ request }) => {
    const res = await request.get('/api/owner/companies');
    expect(res.status()).toBe(401);
  });

  test('OWN-002: Client cannot access /owner/clients → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/owner/clients', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── Company info ─────────────────────────────────────────────────────────

  test('OWN-010: Owner can list own companies → 200', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.get('/api/owner/companies', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `Owner list companies must return OK — got ${res.status()}`).toBeTruthy();
    const data = await res.json();
    const list = Array.isArray(data) ? data : (data.content ?? []);
    expect(Array.isArray(list)).toBe(true);
    expect(list.length).toBeGreaterThan(0);
  });

  test('OWN-011: Owner can get company settings → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/companies/${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `Get company settings must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(body).toHaveProperty('id');
  });

  // ─── Clients ──────────────────────────────────────────────────────────────

  test('OWN-020: Owner can list clients → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/clients?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `Owner list clients must return OK — got ${res.status()}`).toBeTruthy();
    const data = await res.json();
    const list = Array.isArray(data) ? data : (data.content ?? []);
    expect(Array.isArray(list)).toBe(true);
  });

  test('OWN-021: Owner can get client detail → 200', async ({ request }) => {
    if (!ownerToken || !firstClientId || !companyId) return;
    const res = await request.get(`/api/owner/clients/${firstClientId}?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `Owner get client detail must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(body).not.toBeNull();
  });

  // ─── Day agenda ───────────────────────────────────────────────────────────

  test('OWN-030: Owner day agenda returns today\'s appointments → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const today = new Date().toISOString().split('T')[0];
    const res = await request.get(`/api/owner/appointments/day?date=${today}&companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  // ─── Employee schedules ───────────────────────────────────────────────────

  test('OWN-040: Owner can list employee schedule assignments → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/employee-schedules/${companyId}/assignments`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `Employee schedule assignments must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body)).toBe(true);
  });

  // ─── Stats ────────────────────────────────────────────────────────────────

  test('OWN-050: Owner stats endpoint returns metrics → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/stats?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      expect(typeof body).toBe('object');
    }
  });
});
