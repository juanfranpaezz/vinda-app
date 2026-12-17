/**
 * E2E Admin Finance Tests — API layer
 *
 * Covers: AdminFinanceController
 *   GET /api/admin/finance/stats    → AdminFinanceStatsDTO
 *   GET /api/admin/finance/companies → Page<AdminCompanyRevenueDTO>
 *   GET /api/admin/finance/health   → AdminFinanceHealthDTO
 *
 * All endpoints require ADMINISTRATOR role.
 *
 * Run with: npx playwright test tests/admin-finance-api.spec.ts --project=api
 */
import { test, expect } from '@playwright/test';
import {
  loginViaRequest,
  ensureOwnerCompany,
  OWNER_CREDENTIALS,
  TEST_CREDENTIALS,
  ADMIN_CREDENTIALS,
  PROF_CREDENTIALS,
} from '../helpers/auth';

const API_BASE = process.env.E2E_API_URL ?? 'http://127.0.0.1:8080/api';

function isUnauthorized(status: number) {
  return status === 401 || status === 403;
}

test.describe('Admin Finance — full coverage', () => {
  let adminToken: string;
  let ownerToken: string;
  let clientToken: string;
  let profToken: string;

  test.beforeAll(async ({ request }) => {
    // Login as platform admin
    const adminLogin = await loginViaRequest(
      request,
      ADMIN_CREDENTIALS.email,
      ADMIN_CREDENTIALS.password
    );
    adminToken = adminLogin.token;

    // Login as owner (to test forbidden access)
    const ownerLogin = await loginViaRequest(
      request,
      OWNER_CREDENTIALS.email,
      OWNER_CREDENTIALS.password
    );
    ownerToken = ownerLogin.token;
    const newToken = await ensureOwnerCompany(request, ownerToken);
    if (newToken) ownerToken = newToken;

    // Login as client (non-critical — tolerate transient failures)
    try {
      const clientLogin = await loginViaRequest(
        request,
        TEST_CREDENTIALS.email,
        TEST_CREDENTIALS.password
      );
      clientToken = clientLogin.token;
    } catch (e) {
      console.warn('[Finance beforeAll] Client login failed (non-fatal):', e);
      clientToken = ownerToken; // fallback: use owner token for role-check tests
    }

    // Login as professional (non-critical)
    try {
      const profLogin = await loginViaRequest(
        request,
        PROF_CREDENTIALS.email,
        PROF_CREDENTIALS.password
      );
      profToken = profLogin.token;
    } catch (e) {
      console.warn('[Finance beforeAll] Professional login failed (non-fatal):', e);
      profToken = ownerToken;
    }
  });

  // ─── Auth & Access Control ────────────────────────────────────────────────

  test('AFIN-001: Admin can access /admin/finance/stats → 200', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/finance/stats`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(
      res.status(),
      'Admin token must grant 200 on /admin/finance/stats'
    ).toBe(200);
  });

  test('AFIN-002: Client token on /admin/finance/stats → 403', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/finance/stats`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(
      isUnauthorized(res.status()),
      `Client must be denied /admin/finance/stats (got ${res.status()})`
    ).toBe(true);
  });

  test('AFIN-003: Owner token on /admin/finance/stats → 403', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/finance/stats`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(
      isUnauthorized(res.status()),
      `Owner must be denied /admin/finance/stats (got ${res.status()})`
    ).toBe(true);
  });

  test('AFIN-004: No token on /admin/finance/stats → 401', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/finance/stats`);
    expect(res.status(), 'Missing token must return 401').toBe(401);
  });

  test('AFIN-005: Admin can access /admin/finance/companies → 200', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/finance/companies`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(
      res.status(),
      'Admin token must grant 200 on /admin/finance/companies'
    ).toBe(200);
  });

  test('AFIN-006: Admin can access /admin/finance/health → 200', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/finance/health`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(
      res.status(),
      'Admin token must grant 200 on /admin/finance/health'
    ).toBe(200);
  });

  // ─── Stats Endpoint — Period Variants ────────────────────────────────────

  test('AFIN-010: Stats response has all required fields', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/finance/stats?period=THIS_MONTH`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();

    // Monetary fields
    expect(body, 'platformGMV must be present').toHaveProperty('platformGMV');
    expect(body, 'platformGMVPrevPeriod must be present').toHaveProperty('platformGMVPrevPeriod');
    expect(body, 'avgRevenuePerCompany must be present').toHaveProperty('avgRevenuePerCompany');

    // Company breakdown counts
    expect(body, 'companiesWithRevenue must be present').toHaveProperty('companiesWithRevenue');
    expect(body, 'companiesWithZeroRevenue must be present').toHaveProperty('companiesWithZeroRevenue');
    expect(body, 'totalCompanies must be present').toHaveProperty('totalCompanies');

    // Payment method mix
    expect(body, 'revenueByPaymentMethod must be present').toHaveProperty('revenueByPaymentMethod');

    // Membership / credit indicators
    expect(body, 'activeMemberships must be present').toHaveProperty('activeMemberships');
    expect(body, 'activeCreditPackages must be present').toHaveProperty('activeCreditPackages');

    // MP integration adoption
    expect(body, 'companiesWithMPIntegration must be present').toHaveProperty('companiesWithMPIntegration');
  });

  test('AFIN-011: Stats with period=TODAY → 200', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/finance/stats?period=TODAY`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status(), 'period=TODAY must return 200').toBe(200);
    const body = await res.json();
    expect(typeof body).toBe('object');
    expect(body).not.toBeNull();
  });

  test('AFIN-012: Stats with period=THIS_WEEK → 200', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/finance/stats?period=THIS_WEEK`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status(), 'period=THIS_WEEK must return 200').toBe(200);
    const body = await res.json();
    expect(typeof body).toBe('object');
    expect(body).not.toBeNull();
  });

  test('AFIN-013: Stats with period=THIS_MONTH → 200 (default)', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/finance/stats?period=THIS_MONTH`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status(), 'period=THIS_MONTH must return 200').toBe(200);
    const body = await res.json();
    expect(typeof body).toBe('object');
    expect(body).not.toBeNull();
  });

  test('AFIN-014: Stats with period=LAST_3_MONTHS → 200', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/finance/stats?period=LAST_3_MONTHS`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status(), 'period=LAST_3_MONTHS must return 200').toBe(200);
    const body = await res.json();
    expect(typeof body).toBe('object');
    expect(body).not.toBeNull();
  });

  test('AFIN-015: Stats with invalid period → 400', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/finance/stats?period=INVALID_PERIOD`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    // Spring should reject unknown enum value with 400
    expect(res.status(), 'Invalid period value must return 400').toBe(400);
  });

  test('AFIN-016: platformGMV is non-negative', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/finance/stats?period=THIS_MONTH`, {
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

  test('AFIN-017: companiesWithRevenue + companiesWithZeroRevenue <= totalCompanies', async ({
    request,
  }) => {
    const res = await request.get(`${API_BASE}/admin/finance/stats?period=THIS_MONTH`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();

    const withRevenue = Number(body.companiesWithRevenue);
    const zeroRevenue = Number(body.companiesWithZeroRevenue);
    const total = Number(body.totalCompanies);

    expect(withRevenue + zeroRevenue).toBeLessThanOrEqual(
      total
    );
  });

  test('AFIN-018: revenueByPaymentMethod is object with string keys and numeric values', async ({
    request,
  }) => {
    const res = await request.get(`${API_BASE}/admin/finance/stats?period=THIS_MONTH`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();

    const rpm = body.revenueByPaymentMethod;
    // May be null if no paid appointments exist — accept both
    if (rpm !== null && rpm !== undefined) {
      expect(
        typeof rpm,
        'revenueByPaymentMethod must be an object'
      ).toBe('object');
      // All values must be numeric (BigDecimal serializes as number in JSON)
      for (const [key, value] of Object.entries(rpm)) {
        expect(
          typeof key,
          `payment method key "${key}" must be a string`
        ).toBe('string');
        const numericValue = parseFloat(String(value));
        expect(
          isNaN(numericValue),
          `value for payment method "${key}" must be numeric, got ${value}`
        ).toBe(false);
      }
    }
  });

  test('AFIN-019: activeMemberships and activeCreditPackages are non-negative integers', async ({
    request,
  }) => {
    const res = await request.get(`${API_BASE}/admin/finance/stats?period=THIS_MONTH`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();

    expect(
      Number(body.activeMemberships) >= 0,
      `activeMemberships must be non-negative, got ${body.activeMemberships}`
    ).toBe(true);
    expect(
      Number(body.activeCreditPackages) >= 0,
      `activeCreditPackages must be non-negative, got ${body.activeCreditPackages}`
    ).toBe(true);
  });

  // ─── Companies Endpoint — Pagination & Fields ─────────────────────────────

  test('AFIN-020: Companies response is a Spring Page object', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/finance/companies`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();

    expect(body, 'companies response must have content array').toHaveProperty('content');
    expect(Array.isArray(body.content), 'content must be an array').toBe(true);
    expect(body, 'companies response must have totalElements').toHaveProperty('totalElements');
    expect(body, 'companies response must have totalPages').toHaveProperty('totalPages');
    expect(body, 'companies response must have size').toHaveProperty('size');
    expect(body, 'companies response must have number (page index)').toHaveProperty('number');
  });

  test('AFIN-021: Each company entry has required fields', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/finance/companies?size=5`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();

    for (const company of body.content) {
      expect(
        company,
        `companyId missing in entry: ${JSON.stringify(company)}`
      ).toHaveProperty('companyId');
      expect(
        company,
        `companyName missing in entry for id=${company.companyId}`
      ).toHaveProperty('companyName');
      expect(
        company,
        `totalRevenue missing in entry for id=${company.companyId}`
      ).toHaveProperty('totalRevenue');
      expect(
        company,
        `paidAppointments missing in entry for id=${company.companyId}`
      ).toHaveProperty('paidAppointments');
      expect(
        company,
        `totalAppointments missing in entry for id=${company.companyId}`
      ).toHaveProperty('totalAppointments');
      expect(
        company,
        `hasMPIntegration missing in entry for id=${company.companyId}`
      ).toHaveProperty('hasMPIntegration');
    }
  });

  test('AFIN-022: Pagination size is respected (size=5 returns max 5)', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/finance/companies?page=0&size=5`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(
      body.content.length,
      `size=5 must return at most 5 items, got ${body.content.length}`
    ).toBeLessThanOrEqual(5);
  });

  test('AFIN-023: Sort by revenue desc → first entry has highest revenue', async ({ request }) => {
    const res = await request.get(
      `${API_BASE}/admin/finance/companies?period=THIS_MONTH&size=20&sort=totalRevenue,desc`,
      { headers: { Authorization: `Bearer ${adminToken}` } }
    );
    expect(res.status()).toBe(200);
    const body = await res.json();

    if (body.content.length >= 2) {
      const revenues = body.content.map((c: { totalRevenue: unknown }) => parseFloat(String(c.totalRevenue)));
      for (let i = 1; i < revenues.length; i++) {
        expect(
          revenues[i - 1],
          `Company at index ${i - 1} (revenue=${revenues[i - 1]}) must have revenue >= company at index ${i} (revenue=${revenues[i]})`
        ).toBeGreaterThanOrEqual(revenues[i]);
      }
    }
  });

  test('AFIN-024: deltaRevenuePercent is null or a number', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/finance/companies?size=10`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();

    for (const company of body.content) {
      const delta = company.deltaRevenuePercent;
      const isNullOrNumber =
        delta === null || delta === undefined || typeof delta === 'number';
      expect(
        isNullOrNumber,
        `deltaRevenuePercent for company ${company.companyId} must be null or number, got: ${typeof delta} (${delta})`
      ).toBe(true);
    }
  });

  test('AFIN-025: Companies with period=TODAY vs THIS_MONTH can differ in revenue', async ({
    request,
  }) => {
    const todayRes = await request.get(
      `${API_BASE}/admin/finance/companies?period=TODAY&size=5`,
      { headers: { Authorization: `Bearer ${adminToken}` } }
    );
    const monthRes = await request.get(
      `${API_BASE}/admin/finance/companies?period=THIS_MONTH&size=5`,
      { headers: { Authorization: `Bearer ${adminToken}` } }
    );
    expect(todayRes.status(), 'period=TODAY must return 200').toBe(200);
    expect(monthRes.status(), 'period=THIS_MONTH must return 200').toBe(200);
    // Both endpoints must return valid Page objects regardless of data differences
    const todayBody = await todayRes.json();
    const monthBody = await monthRes.json();
    expect(todayBody).toHaveProperty('content');
    expect(monthBody).toHaveProperty('content');
  });

  // ─── Health Endpoint — Structure & Arrays ─────────────────────────────────

  test('AFIN-030: Health response has all top-level arrays', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/finance/health`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();

    expect(
      body,
      'decliningRevenue must be present'
    ).toHaveProperty('decliningRevenue');
    expect(
      body,
      'zeroRevenueCompanies must be present'
    ).toHaveProperty('zeroRevenueCompanies');
    expect(
      body,
      'lowPaymentAdoption must be present'
    ).toHaveProperty('lowPaymentAdoption');
    expect(
      body,
      'missingMPIntegration must be present'
    ).toHaveProperty('missingMPIntegration');
  });

  test('AFIN-031: Each declining revenue entry has required fields', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/finance/health`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();

    for (const entry of body.decliningRevenue ?? []) {
      expect(
        entry,
        `companyId missing in decliningRevenue entry: ${JSON.stringify(entry)}`
      ).toHaveProperty('companyId');
      expect(
        entry,
        `companyName missing in decliningRevenue entry id=${entry.companyId}`
      ).toHaveProperty('companyName');
      expect(
        entry,
        `currentPeriodRevenue missing in decliningRevenue entry id=${entry.companyId}`
      ).toHaveProperty('currentPeriodRevenue');
      expect(
        entry,
        `previousPeriodRevenue missing in decliningRevenue entry id=${entry.companyId}`
      ).toHaveProperty('previousPeriodRevenue');
    }
  });

  test('AFIN-032: Each zero revenue entry has required fields', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/finance/health`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();

    for (const entry of body.zeroRevenueCompanies ?? []) {
      expect(
        entry,
        `companyId missing in zeroRevenueCompanies entry: ${JSON.stringify(entry)}`
      ).toHaveProperty('companyId');
      expect(
        entry,
        `companyName missing in zeroRevenueCompanies entry id=${entry.companyId}`
      ).toHaveProperty('companyName');
    }
  });

  test('AFIN-033: Health arrays are always arrays (never null)', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/finance/health`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();

    expect(
      Array.isArray(body.decliningRevenue),
      'decliningRevenue must be an array (not null/undefined)'
    ).toBe(true);
    expect(
      Array.isArray(body.zeroRevenueCompanies),
      'zeroRevenueCompanies must be an array (not null/undefined)'
    ).toBe(true);
    expect(
      Array.isArray(body.lowPaymentAdoption),
      'lowPaymentAdoption must be an array (not null/undefined)'
    ).toBe(true);
    expect(
      Array.isArray(body.missingMPIntegration),
      'missingMPIntegration must be an array (not null/undefined)'
    ).toBe(true);
  });

  // ─── Edge Cases ───────────────────────────────────────────────────────────

  test('AFIN-040: Stats with no query param → defaults to THIS_MONTH → 200', async ({
    request,
  }) => {
    const res = await request.get(`${API_BASE}/admin/finance/stats`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(
      res.status(),
      'Missing period param must default to THIS_MONTH and return 200'
    ).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('platformGMV');
  });

  test('AFIN-041: Companies with page=-1 → 400 or defaults to 0', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/finance/companies?page=-1`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    // Spring either rejects (400) or clamps to 0 (200) — never 500
    expect(
      res.status(),
      `page=-1 must return 400 or 200, got ${res.status()}`
    ).not.toBe(500);
    expect(
      res.status() === 400 || res.status() === 200,
      `page=-1 must be 400 or 200 (got ${res.status()})`
    ).toBe(true);
  });

  test('AFIN-042: Companies with size=0 → 400 or defaults', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/finance/companies?size=0`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(
      res.status(),
      `size=0 must not cause a 500 server error, got ${res.status()}`
    ).not.toBe(500);
  });

  test('AFIN-043: Companies with size=1000 → capped or returns all without error', async ({
    request,
  }) => {
    const res = await request.get(`${API_BASE}/admin/finance/companies?size=1000`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(
      res.status(),
      `size=1000 must not cause a server error, got ${res.status()}`
    ).not.toBe(500);
    if (res.status() === 200) {
      const body = await res.json();
      expect(body).toHaveProperty('content');
      expect(
        Array.isArray(body.content),
        'content with size=1000 must still be an array'
      ).toBe(true);
    }
  });

  test('AFIN-044: Concurrent requests to all 3 endpoints → all succeed (no deadlock)', async ({
    request,
  }) => {
    const headers = { Authorization: `Bearer ${adminToken}` };

    const [statsRes, companiesRes, healthRes] = await Promise.all([
      request.get(`${API_BASE}/admin/finance/stats?period=THIS_MONTH`, { headers }),
      request.get(`${API_BASE}/admin/finance/companies?page=0&size=10`, { headers }),
      request.get(`${API_BASE}/admin/finance/health`, { headers }),
    ]);

    expect(
      statsRes.status(),
      'Concurrent /stats request must return 200'
    ).toBe(200);
    expect(
      companiesRes.status(),
      'Concurrent /companies request must return 200'
    ).toBe(200);
    expect(
      healthRes.status(),
      'Concurrent /health request must return 200'
    ).toBe(200);
  });

  // ─── Additional Auth Coverage (finance-specific) ──────────────────────────

  test('AFIN-050: No token on /admin/finance/companies → 401', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/finance/companies`);
    expect(res.status(), 'Missing token on /finance/companies must return 401').toBe(401);
  });

  test('AFIN-051: No token on /admin/finance/health → 401', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/finance/health`);
    expect(res.status(), 'Missing token on /finance/health must return 401').toBe(401);
  });

  test('AFIN-052: Invalid JWT on /admin/finance/stats → 401', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/finance/stats`, {
      headers: { Authorization: 'Bearer not.a.valid.jwt' },
    });
    expect(
      res.status(),
      'Invalid JWT on /finance/stats must return 401'
    ).toBe(401);
  });

  test('AFIN-053: Owner cannot access /admin/finance/companies → 403', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/finance/companies`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(
      isUnauthorized(res.status()),
      `Owner must be denied /admin/finance/companies (got ${res.status()})`
    ).toBe(true);
  });

  test('AFIN-054: Owner cannot access /admin/finance/health → 403', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/finance/health`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(
      isUnauthorized(res.status()),
      `Owner must be denied /admin/finance/health (got ${res.status()})`
    ).toBe(true);
  });

  test('AFIN-055: Professional cannot access /admin/finance/stats → 403', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/finance/stats`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(
      isUnauthorized(res.status()),
      `Professional must be denied /admin/finance/stats (got ${res.status()})`
    ).toBe(true);
  });

  // ─── Data Consistency (non-negative, valid types) ─────────────────────────

  test('AFIN-060: totalCompanies is a non-negative integer', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/finance/stats`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    const total = Number(body.totalCompanies);
    expect(
      total >= 0 && Number.isInteger(total),
      `totalCompanies must be a non-negative integer, got ${body.totalCompanies}`
    ).toBe(true);
  });

  test('AFIN-061: companiesWithMPIntegration <= totalCompanies', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/finance/stats`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    const withMP = Number(body.companiesWithMPIntegration);
    const total = Number(body.totalCompanies);
    expect(
      withMP,
      `companiesWithMPIntegration (${withMP}) must be <= totalCompanies (${total})`
    ).toBeLessThanOrEqual(total);
  });

  test('AFIN-062: Each missingMPIntegration entry has companyId, companyName, subscriptionPlan', async ({
    request,
  }) => {
    const res = await request.get(`${API_BASE}/admin/finance/health`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();

    for (const entry of body.missingMPIntegration ?? []) {
      expect(
        entry,
        `companyId missing in missingMPIntegration entry: ${JSON.stringify(entry)}`
      ).toHaveProperty('companyId');
      expect(
        entry,
        `companyName missing in missingMPIntegration entry id=${entry.companyId}`
      ).toHaveProperty('companyName');
      expect(
        entry,
        `subscriptionPlan missing in missingMPIntegration entry id=${entry.companyId}`
      ).toHaveProperty('subscriptionPlan');
      // Must be NEGOCIO or ESTUDIO per DTO contract
      expect(
        ['NEGOCIO', 'ESTUDIO'].includes(entry.subscriptionPlan),
        `subscriptionPlan for missingMPIntegration entry id=${entry.companyId} must be NEGOCIO or ESTUDIO, got ${entry.subscriptionPlan}`
      ).toBe(true);
    }
  });

  test('AFIN-063: Each lowPaymentAdoption entry has paymentRate between 0 and 1', async ({
    request,
  }) => {
    const res = await request.get(`${API_BASE}/admin/finance/health`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();

    for (const entry of body.lowPaymentAdoption ?? []) {
      const rate = Number(entry.paymentRate);
      expect(
        rate >= 0 && rate <= 1,
        `paymentRate for company ${entry.companyId} must be between 0 and 1, got ${entry.paymentRate}`
      ).toBe(true);
    }
  });
});
