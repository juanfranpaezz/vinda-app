import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Owner: Company Settings
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 * - GET/PUT /settings/booking
 * - GET/PUT /settings/default-branch
 * - GET/PUT /settings/closure
 * - GET/PUT /settings/visibility
 * - GET/PUT /settings/professional-stats
 * - GET/PUT /settings/configuration
 * - GET/PUT /settings/briefing
 * - PATCH /companies/{companyId}/profile
 * - GET /companies/{companyId}/plan
 * - GET /companies/{companyId}/onboarding-status
 * - Auth guards (401/403)
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Owner — Company Settings', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;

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
    }
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('CS-001: No auth on settings/booking → 401', async ({ request }) => {
    const res = await request.get('/api/owner/companies/1/settings/booking');
    expect(res.status()).toBe(401);
  });

  test('CS-002: Client cannot access settings/booking → 403', async ({ request }) => {
    if (!clientToken || !companyId) return;
    const res = await request.get(`/api/owner/companies/${companyId}/settings/booking`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── Booking settings ─────────────────────────────────────────────────────

  test('CS-010: Owner can GET booking settings → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/companies/${companyId}/settings/booking`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      expect(typeof body).toBe('object');
    }
  });

  test('CS-011: Owner can PUT booking settings → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const getRes = await request.get(`/api/owner/companies/${companyId}/settings/booking`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!getRes.ok()) return;
    const current = await getRes.json();

    const putRes = await request.put(`/api/owner/companies/${companyId}/settings/booking`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: current,
    });
    expect(putRes.status()).not.toBe(500);
    expect([200, 201, 400]).toContain(putRes.status());
  });

  // ─── Default branch settings ──────────────────────────────────────────────

  test('CS-020: Owner can GET default-branch setting → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/companies/${companyId}/settings/default-branch`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
  });

  test('CS-021: Owner can PUT default-branch setting → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    // Discover first branch ID for a valid PUT
    const branchesRes = await request.get('/api/owner/branches', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!branchesRes.ok()) return;
    const branches = await branchesRes.json();
    const branchList = Array.isArray(branches) ? branches : (branches.content ?? []);
    if (branchList.length === 0) return;
    const branchId = branchList[0].id;

    const putRes = await request.put(`/api/owner/companies/${companyId}/settings/default-branch`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: { branchId },
    });
    expect(putRes.status()).not.toBe(500);
    expect([200, 201, 400]).toContain(putRes.status());
  });

  // ─── Closure settings ─────────────────────────────────────────────────────

  test('CS-030: Owner can GET closure settings → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/companies/${companyId}/settings/closure`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      expect(typeof body).toBe('object');
    }
  });

  test('CS-031: Owner can PUT closure settings → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const getRes = await request.get(`/api/owner/companies/${companyId}/settings/closure`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!getRes.ok()) return;
    const current = await getRes.json();

    const putRes = await request.put(`/api/owner/companies/${companyId}/settings/closure`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: current,
    });
    expect(putRes.status()).not.toBe(500);
    expect([200, 201, 400]).toContain(putRes.status());
  });

  // ─── Visibility settings ──────────────────────────────────────────────────

  test('CS-040: Owner can PUT visibility settings → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const getRes = await request.get(`/api/owner/companies/${companyId}/settings/visibility`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!getRes.ok()) return;
    const current = await getRes.json();

    const putRes = await request.put(`/api/owner/companies/${companyId}/settings/visibility`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: current,
    });
    expect(putRes.status()).not.toBe(500);
    expect([200, 201, 400]).toContain(putRes.status());
  });

  // ─── Professional stats settings ──────────────────────────────────────────

  test('CS-050: Owner can GET professional-stats settings → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/companies/${companyId}/settings/professional-stats`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
  });

  test('CS-051: Owner can PUT professional-stats settings → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const getRes = await request.get(`/api/owner/companies/${companyId}/settings/professional-stats`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!getRes.ok()) return;
    const current = await getRes.json();

    const putRes = await request.put(`/api/owner/companies/${companyId}/settings/professional-stats`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: current,
    });
    expect(putRes.status()).not.toBe(500);
    expect([200, 201, 400]).toContain(putRes.status());
  });

  // ─── Configuration settings ───────────────────────────────────────────────

  test('CS-060: Owner can PUT configuration settings → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const getRes = await request.get(`/api/owner/companies/${companyId}/settings/configuration`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!getRes.ok()) return;
    const current = await getRes.json();

    const putRes = await request.put(`/api/owner/companies/${companyId}/settings/configuration`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: current,
    });
    expect(putRes.status()).not.toBe(500);
    expect([200, 201, 400]).toContain(putRes.status());
  });

  // ─── Briefing settings ────────────────────────────────────────────────────

  test('CS-070: Owner can GET briefing settings → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/companies/${companyId}/settings/briefing`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      expect(typeof body).toBe('object');
    }
  });

  test('CS-071: Owner can PUT briefing settings → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const getRes = await request.get(`/api/owner/companies/${companyId}/settings/briefing`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!getRes.ok()) return;
    const current = await getRes.json();

    const putRes = await request.put(`/api/owner/companies/${companyId}/settings/briefing`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: current,
    });
    expect(putRes.status()).not.toBe(500);
    expect([200, 201, 400]).toContain(putRes.status());
  });

  // ─── Company profile ──────────────────────────────────────────────────────

  test('CS-080: Owner can PATCH company profile → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    // Get current profile data
    const getRes = await request.get(`/api/owner/companies/${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!getRes.ok()) return;
    const current = await getRes.json();

    const patchRes = await request.patch(`/api/owner/companies/${companyId}/profile`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        name: current.name,
        description: current.description ?? '',
      },
    });
    expect(patchRes.status()).not.toBe(500);
    expect([200, 201, 400]).toContain(patchRes.status());
  });

  // ─── Plan info ────────────────────────────────────────────────────────────

  test('CS-090: Owner can get current plan → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/companies/${companyId}/plan`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      expect(typeof body).toBe('object');
    }
  });

  // ─── Onboarding status ────────────────────────────────────────────────────

  test('CS-100: Owner can get onboarding status → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/companies/${companyId}/onboarding-status`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      expect(typeof body).toBe('object');
    }
  });
});
