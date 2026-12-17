import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Admin Finance API
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: AdminFinanceController
 *   GET /api/admin/finance/stats
 *   GET /api/admin/finance/companies
 *   GET /api/admin/finance/health
 */

const ADMIN_EMAIL = process.env.E2E_ADMIN_EMAIL ?? 'vindaappteam@gmail.com';
const ADMIN_PASSWORD = process.env.E2E_ADMIN_PASSWORD ?? 'REDACTED_DEV_ADMIN_PASSWORD';
const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';

function isUnauthorized(status: number): boolean {
  return status === 401 || status === 403;
}

test.describe('smoke-admin-finance — AdminFinanceController', () => {
  let adminToken: string;
  let ownerToken: string;

  test.beforeAll(async ({ request }) => {
    adminToken = await smokeLogin(request, ADMIN_EMAIL, ADMIN_PASSWORD);

    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);
  });

  // ─── Access Control ────────────────────────────────────────────────────────

  test('AFIN-001: Admin can access /admin/finance/stats → 200', async ({ request }) => {
    const res = await request.get('/api/admin/finance/stats', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status(), 'Admin token must grant 200 on /admin/finance/stats').toBe(200);
  });

  test('AFIN-004: No token → /admin/finance/stats returns 401', async ({ request }) => {
    const res = await request.get('/api/admin/finance/stats');
    expect(res.status(), 'Missing token must return 401').toBe(401);
  });

  test('AFIN-005: Admin can access /admin/finance/companies → 200', async ({ request }) => {
    const res = await request.get('/api/admin/finance/companies', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status(), 'Admin token must grant 200 on /admin/finance/companies').toBe(200);
  });

  test('AFIN-006: Admin can access /admin/finance/health → 200', async ({ request }) => {
    const res = await request.get('/api/admin/finance/health', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status(), 'Admin token must grant 200 on /admin/finance/health').toBe(200);
  });

  test('AFIN-003: Owner token on /admin/finance/stats → 403', async ({ request }) => {
    const res = await request.get('/api/admin/finance/stats', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(
      isUnauthorized(res.status()),
      `Owner must be denied /admin/finance/stats (got ${res.status()})`
    ).toBe(true);
  });

  test('AFIN-052: Invalid JWT → /admin/finance/stats returns 401', async ({ request }) => {
    const res = await request.get('/api/admin/finance/stats', {
      headers: { Authorization: 'Bearer not.a.valid.jwt' },
    });
    expect(res.status(), 'Invalid JWT on /finance/stats must return 401').toBe(401);
  });

  // ─── Stats Endpoint — Period Variants ─────────────────────────────────────

  test('AFIN-010: Stats response has all required fields', async ({ request }) => {
    const res = await request.get('/api/admin/finance/stats?period=THIS_MONTH', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();

    expect(body, 'platformGMV must be present').toHaveProperty('platformGMV');
    expect(body, 'platformGMVPrevPeriod must be present').toHaveProperty('platformGMVPrevPeriod');
    expect(body, 'companiesWithRevenue must be present').toHaveProperty('companiesWithRevenue');
    expect(body, 'totalCompanies must be present').toHaveProperty('totalCompanies');
    expect(body, 'revenueByPaymentMethod must be present').toHaveProperty('revenueByPaymentMethod');
    expect(body, 'activeMemberships must be present').toHaveProperty('activeMemberships');
    expect(body, 'activeCreditPackages must be present').toHaveProperty('activeCreditPackages');
    expect(body, 'companiesWithMPIntegration must be present').toHaveProperty('companiesWithMPIntegration');
  });

  test('AFIN-011: Stats with period=TODAY → 200', async ({ request }) => {
    const res = await request.get('/api/admin/finance/stats?period=TODAY', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status(), 'period=TODAY must return 200').toBe(200);
    const body = await res.json();
    expect(typeof body).toBe('object');
  });

  test('AFIN-012: Stats with period=THIS_WEEK → 200', async ({ request }) => {
    const res = await request.get('/api/admin/finance/stats?period=THIS_WEEK', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status(), 'period=THIS_WEEK must return 200').toBe(200);
  });

  test('AFIN-015: Stats with invalid period → 400', async ({ request }) => {
    const res = await request.get('/api/admin/finance/stats?period=INVALID_PERIOD', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status(), 'Invalid period value must return 400').toBe(400);
  });

  test('AFIN-016: platformGMV is non-negative', async ({ request }) => {
    const res = await request.get('/api/admin/finance/stats?period=THIS_MONTH', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    const gmv = parseFloat(body.platformGMV);
    expect(
      isNaN(gmv) || gmv >= 0,
      `platformGMV must be non-negative, got: ${body.platformGMV}`
    ).toBe(true);
  });

  test('AFIN-017: companiesWithRevenue + companiesWithZeroRevenue <= totalCompanies', async ({ request }) => {
    const res = await request.get('/api/admin/finance/stats?period=THIS_MONTH', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    const withRevenue = Number(body.companiesWithRevenue);
    const zeroRevenue = Number(body.companiesWithZeroRevenue ?? 0);
    const total = Number(body.totalCompanies);
    expect(withRevenue + zeroRevenue).toBeLessThanOrEqual(total);
  });

  test('AFIN-019: activeMemberships and activeCreditPackages are non-negative', async ({ request }) => {
    const res = await request.get('/api/admin/finance/stats?period=THIS_MONTH', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(Number(body.activeMemberships) >= 0, 'activeMemberships must be non-negative').toBe(true);
    expect(Number(body.activeCreditPackages) >= 0, 'activeCreditPackages must be non-negative').toBe(true);
  });

  // ─── Companies Endpoint ────────────────────────────────────────────────────

  test('AFIN-020: Companies response is a Spring Page object', async ({ request }) => {
    const res = await request.get('/api/admin/finance/companies', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body, 'companies response must have content array').toHaveProperty('content');
    expect(Array.isArray(body.content), 'content must be an array').toBe(true);
    expect(body, 'companies response must have totalElements').toHaveProperty('totalElements');
  });

  test('AFIN-021: Each company entry has required fields', async ({ request }) => {
    const res = await request.get('/api/admin/finance/companies?size=5', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    for (const company of body.content) {
      expect(company, `companyId missing in entry`).toHaveProperty('companyId');
      expect(company, `companyName missing`).toHaveProperty('companyName');
      expect(company, `totalRevenue missing`).toHaveProperty('totalRevenue');
      expect(company, `totalAppointments missing`).toHaveProperty('totalAppointments');
      expect(company, `hasMPIntegration missing`).toHaveProperty('hasMPIntegration');
    }
  });

  test('AFIN-022: Pagination size is respected (size=5 returns max 5)', async ({ request }) => {
    const res = await request.get('/api/admin/finance/companies?page=0&size=5', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body.content.length).toBeLessThanOrEqual(5);
  });

  test('AFIN-044: Concurrent requests to all 3 endpoints succeed', async ({ request }) => {
    const headers = { Authorization: `Bearer ${adminToken}` };
    const [statsRes, companiesRes, healthRes] = await Promise.all([
      request.get('/api/admin/finance/stats?period=THIS_MONTH', { headers }),
      request.get('/api/admin/finance/companies?page=0&size=10', { headers }),
      request.get('/api/admin/finance/health', { headers }),
    ]);
    expect(statsRes.status(), 'Concurrent /stats must return 200').toBe(200);
    expect(companiesRes.status(), 'Concurrent /companies must return 200').toBe(200);
    expect(healthRes.status(), 'Concurrent /health must return 200').toBe(200);
  });

  // ─── Health Endpoint ───────────────────────────────────────────────────────

  test('AFIN-030: Health response has all top-level arrays', async ({ request }) => {
    const res = await request.get('/api/admin/finance/health', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body, 'decliningRevenue must be present').toHaveProperty('decliningRevenue');
    expect(body, 'zeroRevenueCompanies must be present').toHaveProperty('zeroRevenueCompanies');
    expect(body, 'lowPaymentAdoption must be present').toHaveProperty('lowPaymentAdoption');
    expect(body, 'missingMPIntegration must be present').toHaveProperty('missingMPIntegration');
  });

  test('AFIN-033: Health arrays are always arrays (never null)', async ({ request }) => {
    const res = await request.get('/api/admin/finance/health', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(Array.isArray(body.decliningRevenue), 'decliningRevenue must be array').toBe(true);
    expect(Array.isArray(body.zeroRevenueCompanies), 'zeroRevenueCompanies must be array').toBe(true);
    expect(Array.isArray(body.lowPaymentAdoption), 'lowPaymentAdoption must be array').toBe(true);
    expect(Array.isArray(body.missingMPIntegration), 'missingMPIntegration must be array').toBe(true);
  });

  test('AFIN-061: companiesWithMPIntegration <= totalCompanies', async ({ request }) => {
    const res = await request.get('/api/admin/finance/stats', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    const withMP = Number(body.companiesWithMPIntegration);
    const total = Number(body.totalCompanies);
    expect(withMP, `companiesWithMPIntegration (${withMP}) must be <= totalCompanies (${total})`).toBeLessThanOrEqual(total);
  });
});
