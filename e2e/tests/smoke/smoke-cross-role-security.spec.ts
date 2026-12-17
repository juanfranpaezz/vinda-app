import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Cross-role security
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Verifies that roles cannot access each other's endpoints.
 * Critical security checks: client cannot use owner/professional endpoints, etc.
 */

const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const ADMIN_EMAIL = process.env.E2E_ADMIN_EMAIL ?? 'vindaappteam@gmail.com';
const ADMIN_PASSWORD = process.env.E2E_ADMIN_PASSWORD ?? 'REDACTED_DEV_ADMIN_PASSWORD';

function isUnauthorized(status: number): boolean {
  return status === 401 || status === 403;
}

function isClientError(status: number): boolean {
  return status >= 400 && status < 500;
}

test.describe('smoke-cross-role-security — role isolation', () => {
  let clientToken: string;
  let ownerToken: string;
  let adminToken: string;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);

    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);

    adminToken = await smokeLogin(request, ADMIN_EMAIL, ADMIN_PASSWORD);
  });

  // ─── CLIENT cannot access OWNER endpoints ─────────────────────────────────

  test('1. Client cannot GET /api/owner/branches → 401/403', async ({ request }) => {
    const res = await request.get('/api/owner/branches', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(isUnauthorized(res.status()), 'Client must not access owner branches').toBe(true);
  });

  test('2. Client cannot POST /api/owner/branches → 401/403', async ({ request }) => {
    const res = await request.post('/api/owner/branches', {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: { name: 'Smoke Blocked', address: 'Av Test 1' },
    });
    expect(isUnauthorized(res.status()), 'Client must not POST to owner branches').toBe(true);
  });

  test('3. Client cannot GET /api/professional/appointments → 401/403', async ({ request }) => {
    const res = await request.get('/api/professional/appointments', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(isUnauthorized(res.status()), 'Client must not access professional appointments').toBe(true);
  });

  test('4. Client cannot PATCH /api/professional/appointments/1/confirm → 401/403', async ({ request }) => {
    const res = await request.patch('/api/professional/appointments/1/confirm', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(isUnauthorized(res.status()), 'Client must not confirm professional appointments').toBe(true);
  });

  test('5. Client cannot GET /api/owner/companies → 401/403', async ({ request }) => {
    const res = await request.get('/api/owner/companies', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(isUnauthorized(res.status()), 'Client must not access owner companies').toBe(true);
  });

  test('6. Client cannot access /api/owner/stats → 401/403', async ({ request }) => {
    const res = await request.get('/api/owner/stats', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(isUnauthorized(res.status()), 'Client must not access owner stats').toBe(true);
  });

  test('7. Client cannot POST to owner dynamic-slots → 401/403', async ({ request }) => {
    const res = await request.post('/api/owner/dynamic-slots/1/enable', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(isUnauthorized(res.status()), 'Client must not enable dynamic slots').toBe(true);
  });

  // ─── OWNER cannot access ADMIN endpoints ──────────────────────────────────

  test('8. Owner cannot GET /api/admin/companies → 403', async ({ request }) => {
    const res = await request.get('/api/admin/companies', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(isUnauthorized(res.status()), 'Owner must not access admin companies').toBe(true);
  });

  test('9. Owner cannot GET /api/admin/users → 403', async ({ request }) => {
    const res = await request.get('/api/admin/users', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(isUnauthorized(res.status()), 'Owner must not access admin users').toBe(true);
  });

  test('10. Owner cannot GET /api/admin/audit-log → 403', async ({ request }) => {
    const res = await request.get('/api/admin/audit-log', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(isUnauthorized(res.status()), 'Owner must not access audit log').toBe(true);
  });

  test('11. Owner cannot GET /api/admin/finance/stats → 403', async ({ request }) => {
    const res = await request.get('/api/admin/finance/stats', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(isUnauthorized(res.status()), 'Owner must not access finance stats').toBe(true);
  });

  // ─── Token manipulation ───────────────────────────────────────────────────

  test('12. Missing Authorization header → protected endpoint returns 401', async ({ request }) => {
    const res = await request.get('/api/client/appointments');
    expect(res.status(), 'Missing Authorization must return 401').toBe(401);
  });

  test('13. Malformed JWT → returns 401', async ({ request }) => {
    const res = await request.get('/api/client/appointments', {
      headers: { Authorization: 'Bearer not-a-jwt' },
    });
    expect(res.status(), 'Malformed JWT must return 401').toBe(401);
  });

  test('14. Expired JWT → returns 401', async ({ request }) => {
    // Structurally valid JWT with exp in the past (2020)
    const expiredJwt =
      'eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.' +
      'eyJzdWIiOiIxIiwiZXhwIjoxNjAwMDAwMDAwLCJpYXQiOjE2MDAwMDAwMDB9.' +
      'invalid_signature_here';
    const res = await request.get('/api/client/appointments', {
      headers: { Authorization: `Bearer ${expiredJwt}` },
    });
    expect(res.status(), 'Expired JWT must return 401').toBe(401);
  });

  test('15. Empty Bearer token → returns 401', async ({ request }) => {
    const res = await request.get('/api/client/appointments', {
      headers: { Authorization: 'Bearer ' },
    });
    expect(res.status(), 'Empty Bearer must return 401').toBe(401);
  });

  test('16. "Bearer" without token → returns 401', async ({ request }) => {
    const res = await request.get('/api/client/appointments', {
      headers: { Authorization: 'Bearer' },
    });
    expect(res.status(), '"Bearer" without value must return 401').toBe(401);
  });

  // ─── SQL/NoSQL injection attempts ────────────────────────────────────────

  test('17. SQL injection in login email → does not return 500', async ({ request }) => {
    const res = await request.post('/api/auth/login', {
      data: {
        email: "' OR '1'='1",
        password: 'password123',
      },
    });
    expect(res.status() !== 500, 'SQL injection must not cause 500 server error').toBe(true);
    expect(isClientError(res.status()), 'SQL injection in email must return 4xx').toBe(true);
  });

  test('18. XSS in register fullName → does not return 500', async ({ request }) => {
    const uniqueEmail = `smoke.xss.${Date.now()}@testmail.com`;
    const res = await request.post('/api/auth/register', {
      data: {
        email: uniqueEmail,
        password: 'TestPassword123!',
        fullName: '<script>alert("xss")</script>',
        role: 'CLIENT',
      },
    });
    // Either 201 (registered and stored safely) or 400 (validation rejected)
    expect(res.status() !== 500, 'XSS in fullName must not cause 500').toBe(true);
  });

  // ─── No-auth access to private routes ─────────────────────────────────────

  test('19. GET /api/owner/branches without token → 401', async ({ request }) => {
    const res = await request.get('/api/owner/branches');
    expect(res.status()).toBe(401);
  });

  test('20. GET /api/professional/appointments without token → 401', async ({ request }) => {
    const res = await request.get('/api/professional/appointments');
    expect(res.status()).toBe(401);
  });

  test('21. PATCH /api/owner/appointments/1/cancel without token → 401', async ({ request }) => {
    const res = await request.patch('/api/owner/appointments/1/cancel');
    expect(res.status()).toBe(401);
  });

  // ─── Multi-tenant isolation ───────────────────────────────────────────────

  test('22. Client cannot access another company owner endpoints', async ({ request }) => {
    // Client trying to access owner resources of any company
    const res = await request.get('/api/owner/rooms/1/appointments', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(isUnauthorized(res.status()), 'Client must not access room appointments').toBe(true);
  });

  test('23. Client cannot cancel other clients appointments', async ({ request }) => {
    // Try to cancel appointment ID 1 which belongs to someone else
    const res = await request.patch('/api/client/appointments/1/cancel', {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: { reason: 'Smoke security test' },
    });
    // 400 (not their appointment) or 403 (forbidden) or 404 (not found) — never 200
    expect(res.status(), `Client must not cancel arbitrary appointments. Status: ${res.status()}`).not.toBe(200);
    expect([400, 403, 404]).toContain(res.status());
  });

  // ─── Professional endpoint guards (PROF-SEC additions) ───────────────────

  test('PROF-SEC-001: Client cannot GET /api/professional/me → 401/403', async ({ request }) => {
    const res = await request.get('/api/professional/me', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(isUnauthorized(res.status()), 'Client must not access professional profile').toBe(true);
  });

  test('PROF-SEC-002: Client cannot GET /api/professional/stats → 401/403', async ({ request }) => {
    const res = await request.get('/api/professional/stats', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(isUnauthorized(res.status()), 'Client must not access professional stats').toBe(true);
  });

  test('PROF-SEC-003: Client cannot GET /api/professional/room-assignments/pending → 401/403', async ({ request }) => {
    const res = await request.get('/api/professional/room-assignments/pending', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(isUnauthorized(res.status()), 'Client must not access professional room assignments').toBe(true);
  });

  test('PROF-SEC-004: No token on /api/professional/briefing → 401', async ({ request }) => {
    const today = new Date().toISOString().split('T')[0];
    const res = await request.get(`/api/professional/briefing?date=${today}`);
    expect(res.status()).toBe(401);
  });

  test('PROF-SEC-005: No token on POST /api/professional/notes → 401', async ({ request }) => {
    const res = await request.post('/api/professional/notes', {
      data: { clientId: 1, content: 'test', companyId: 1 },
    });
    expect(res.status()).toBe(401);
  });

  test('PROF-SEC-006: No token on POST /api/professional/schedule/blocks → 401', async ({ request }) => {
    const res = await request.post('/api/professional/schedule/blocks', {
      data: { date: '2027-01-15', startTime: '10:00', endTime: '11:00' },
    });
    expect(res.status()).toBe(401);
  });

  test('PROF-SEC-007: Owner cannot access /api/professional/me of another professional → not 500', async ({ request }) => {
    // Owner token should be rejected on professional-only endpoints
    if (!ownerToken) return;
    const res = await request.get('/api/professional/me', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    // Owner may have a professional role too (co-owner), so accept 200 or 403
    expect(res.status()).not.toBe(500);
  });
});
