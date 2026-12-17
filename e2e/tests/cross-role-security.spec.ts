/**
 * E2E Cross-Role Security Tests — Comprehensive
 *
 * Verifies role isolation, token manipulation, edge cases, multi-tenant isolation,
 * rate limiting resilience, and injection attempts.
 */
import { test, expect } from '@playwright/test';
import {
  loginViaRequest,
  ensureOwnerCompany,
  OWNER_CREDENTIALS,
  TEST_CREDENTIALS,
  PROF_CREDENTIALS,
} from '../helpers/auth';

const API_BASE = process.env.E2E_API_URL ?? 'http://localhost:8080/api';

function isUnauthorized(res: { status: () => number }) {
  const s = res.status();
  return s === 401 || s === 403;
}

function isClientError(res: { status: () => number }) {
  const s = res.status();
  return s >= 400 && s < 500;
}

test.describe('Cross-Role Security — comprehensive', () => {
  let clientToken: string;
  let profToken: string;
  let ownerToken: string;

  test.beforeAll(async ({ request }) => {
    const clientLogin = await loginViaRequest(
      request,
      TEST_CREDENTIALS.email,
      TEST_CREDENTIALS.password
    );
    clientToken = clientLogin.token;

    const profLogin = await loginViaRequest(
      request,
      PROF_CREDENTIALS.email,
      PROF_CREDENTIALS.password
    );
    profToken = profLogin.token;

    const ownerLogin = await loginViaRequest(
      request,
      OWNER_CREDENTIALS.email,
      OWNER_CREDENTIALS.password
    );
    ownerToken = ownerLogin.token;
    const newToken = await ensureOwnerCompany(request, ownerToken);
    if (newToken) ownerToken = newToken;
  });

  // ─── Cross-role violations (each role trying the other's endpoints) ───

  test('1. Client tries GET /owner/branches → 401/403', async ({ request }) => {
    const res = await request.get(`${API_BASE}/owner/branches`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(
      isUnauthorized(res),
      'Client must not access owner branches endpoint'
    ).toBe(true);
  });

  test('2. Client tries POST /owner/branches → 401/403', async ({ request }) => {
    const res = await request.post(`${API_BASE}/owner/branches`, {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: { name: 'E2E Blocked', address: 'Av Test 1' },
    });
    expect(
      isUnauthorized(res),
      'Client must not POST to owner branches'
    ).toBe(true);
  });

  test('3. Client tries GET /professional/appointments → 401/403', async ({ request }) => {
    const res = await request.get(`${API_BASE}/professional/appointments`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(
      isUnauthorized(res),
      'Client must not access professional appointments'
    ).toBe(true);
  });

  test('4. Client tries PATCH /professional/appointments/1/confirm → 401/403', async ({
    request,
  }) => {
    const res = await request.patch(
      `${API_BASE}/professional/appointments/1/confirm`,
      {
        headers: { Authorization: `Bearer ${clientToken}` },
      }
    );
    expect(
      isUnauthorized(res),
      'Client must not confirm professional appointments'
    ).toBe(true);
  });

  test('5. Professional tries GET /owner/companies (branches as proxy) → 401/403', async ({
    request,
  }) => {
    const res = await request.get(`${API_BASE}/owner/branches`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(
      isUnauthorized(res),
      'Professional must not access owner branches/companies'
    ).toBe(true);
  });

  test('6. Professional tries POST /owner/dynamic-slots/1/enable → 401/403', async ({
    request,
  }) => {
    const res = await request.post(
      `${API_BASE}/owner/dynamic-slots/1/enable`,
      {
        headers: { Authorization: `Bearer ${profToken}` },
        data: { confirmed: true },
      }
    );
    expect(
      isUnauthorized(res),
      'Professional must not enable dynamic slots'
    ).toBe(true);
  });

  test('7. Professional tries DELETE /owner/branches/1 → 401/403', async ({
    request,
  }) => {
    const res = await request.delete(`${API_BASE}/owner/branches/1`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(
      isUnauthorized(res),
      'Professional must not DELETE owner branches'
    ).toBe(true);
  });

  test('8. Owner tries GET /professional/absences → verify behavior (200 if owner-is-prof, else 403)', async ({
    request,
  }) => {
    const res = await request.get(`${API_BASE}/professional/absences`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    const status = res.status();
    expect(
      status === 200 || status === 403,
      'Owner-as-prof may get 200; owner-only should get 403'
    ).toBe(true);
  });

  // ─── Token manipulation ───

  test('9. Request with invalid/malformed JWT → 401', async ({ request }) => {
    const res = await request.get(`${API_BASE}/client/appointments`, {
      headers: { Authorization: 'Bearer invalid.token.here' },
    });
    expect(
      res.status(),
      'Malformed JWT must return 401'
    ).toBe(401);
  });

  test('10. Request with expired-looking token (random string) → 401', async ({
    request,
  }) => {
    const res = await request.get(`${API_BASE}/client/appointments`, {
      headers: {
        Authorization:
          'Bearer eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.expired.invalid',
      },
    });
    expect(
      res.status(),
      'Invalid/expired token must return 401'
    ).toBe(401);
  });

  test('11. Request with empty Authorization header → 401', async ({
    request,
  }) => {
    const res = await request.get(`${API_BASE}/client/appointments`, {
      headers: { Authorization: '' },
    });
    expect(
      res.status(),
      'Empty Authorization header must return 401'
    ).toBe(401);
  });

  test('12. Request with "Bearer " (no token) → 401', async ({ request }) => {
    const res = await request.get(`${API_BASE}/client/appointments`, {
      headers: { Authorization: 'Bearer ' },
    });
    expect(
      res.status(),
      'Bearer with no token value must return 401'
    ).toBe(401);
  });

  // ─── Edge cases — weird inputs ───

  test('13. GET /services/999999 (non-existent ID) → 404', async ({
    request,
  }) => {
    const res = await request.get(`${API_BASE}/services/999999`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(
      res.status(),
      'Non-existent service ID must return 404, not 500'
    ).toBe(404);
    expect(
      res.status() !== 500,
      'Server must not crash on non-existent service'
    ).toBe(true);
  });

  test('14. GET /branches/999999/services → 404 or empty', async ({
    request,
  }) => {
    const res = await request.get(`${API_BASE}/branches/999999/services`);
    const status = res.status();
    expect(
      status !== 500,
      'Server must not crash on non-existent branch services'
    ).toBe(true);
    if (status === 200) {
      const data = await res.json();
      expect(
        Array.isArray(data),
        'If 200, response must be array'
      ).toBe(true);
    } else {
      expect(
        status === 404 || (status >= 400 && status < 500),
        'Non-200 must be 404 or other 4xx (not 500)'
      ).toBe(true);
    }
  });

  test('15. POST /client/appointments/book-by-slot with empty body → 400', async ({
    request,
  }) => {
    const res = await request.post(
      `${API_BASE}/client/appointments/book-by-slot`,
      {
        headers: { Authorization: `Bearer ${clientToken}` },
        data: {},
      }
    );
    expect(
      res.status() !== 500,
      'Server must not crash on empty body'
    ).toBe(true);
    expect(
      isClientError(res),
      'Empty body must return 4xx (400/422)'
    ).toBe(true);
  });

  test('16. POST /client/appointments/book-by-slot with { slotId: -1 } → 400/404', async ({
    request,
  }) => {
    const res = await request.post(
      `${API_BASE}/client/appointments/book-by-slot`,
      {
        headers: { Authorization: `Bearer ${clientToken}` },
        data: { slotId: -1 },
      }
    );
    expect(
      res.status() !== 500,
      'Server must not crash on invalid slotId'
    ).toBe(true);
    expect(
      isClientError(res),
      'Invalid slotId must return 4xx'
    ).toBe(true);
  });

  test('17. PUT /client/me with { firstName: "" } → 400 or accept', async ({
    request,
  }) => {
    const res = await request.put(`${API_BASE}/client/me`, {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: { firstName: '' },
    });
    expect(
      res.status() !== 500,
      'Server must not crash on empty firstName'
    ).toBe(true);
    const status = res.status();
    expect(
      status === 200 || status === 400 || status === 422,
      'Must return 200 (accept), 400 or 422 (reject)'
    ).toBe(true);
  });

  test('18. PUT /client/me with { email: "not-an-email" } → 400', async ({
    request,
  }) => {
    const res = await request.put(`${API_BASE}/client/me`, {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: { email: 'not-an-email' },
    });
    expect(
      res.status() !== 500,
      'Server must not crash on invalid email'
    ).toBe(true);
    expect(
      isClientError(res),
      'Invalid email must return 4xx'
    ).toBe(true);
  });

  test('19. GET /availability/branch/999999/service/1 with past dates → empty or error', async ({
    request,
  }) => {
    const res = await request.get(
      `${API_BASE}/availability/branch/999999/service/1?startDate=2020-01-01&endDate=2020-01-07`
    );
    expect(
      res.status() !== 500,
      'Server must not crash on past dates / non-existent branch'
    ).toBe(true);
  });

  test('20. GET /availability/branch/1/service/1 with invalid date params → 400', async ({
    request,
  }) => {
    const res = await request.get(
      `${API_BASE}/availability/branch/1/service/1?startDate=invalid&endDate=invalid`
    );
    expect(
      res.status() !== 500,
      'Server must not crash on invalid date format'
    ).toBe(true);
    expect(
      isClientError(res) || res.status() === 200,
      'Invalid dates: return 4xx or 200 with empty'
    ).toBe(true);
  });

  // ─── Multi-tenant isolation ───

  test('21. Owner A should not see Owner B data — access to non-owned companyId → 403', async ({
    request,
  }) => {
    const res = await request.get(
      `${API_BASE}/owner/companies/999999/settings/booking`,
      {
        headers: { Authorization: `Bearer ${ownerToken}` },
      }
    );
    expect(
      res.status() !== 500,
      'Server must not crash on cross-tenant access attempt'
    ).toBe(true);
    expect(
      isUnauthorized(res),
      'Owner must not access another owner company data'
    ).toBe(true);
  });

  test('22. Client accessing another company private data → 403', async ({
    request,
  }) => {
    const res = await request.get(
      `${API_BASE}/owner/companies/1/client-blocks`,
      {
        headers: { Authorization: `Bearer ${clientToken}` },
      }
    );
    expect(
      isUnauthorized(res),
      'Client must not access owner company private endpoints'
    ).toBe(true);
  });

  // ─── Rate limiting / abuse ───

  test('23. Send 10 rapid requests to same endpoint → all should respond (no crash)', async ({
    request,
  }) => {
    const endpoint = `${API_BASE}/client/appointments`;
    const promises = Array.from({ length: 10 }, () =>
      request.get(endpoint, {
        headers: { Authorization: `Bearer ${clientToken}` },
      })
    );
    const results = await Promise.all(promises);
    const allOk = results.every(
      (r) => r.status() === 200 || r.status() === 429 || isClientError(r)
    );
    expect(
      allOk,
      'All 10 rapid requests must complete with 2xx or 4xx (no crash/5xx)'
    ).toBe(true);
    const no500 = results.every((r) => r.status() !== 500);
    expect(no500, 'No request should return 500 (server crash)').toBe(true);
  });

  // ─── SQL injection / XSS (harmless verification) ───

  test('24. GET /services/search?name=\' OR 1=1-- → filtered/empty, NOT all records', async ({
    request,
  }) => {
    const res = await request.get(
      `${API_BASE}/services/search?name=' OR 1=1--`,
      {
        headers: { Authorization: `Bearer ${ownerToken}` },
      }
    );
    expect(
      res.status() !== 500,
      'Server must not crash on SQL-like input'
    ).toBe(true);
    if (res.status() === 200) {
      const body = await res.json();
      const items = Array.isArray(body) ? body : body?.content ?? body?.items ?? [];
      expect(
        items.length < 1000,
        'SQL injection attempt must not return unbounded records (sanity check)'
      ).toBe(true);
    }
  });

  test('25. GET /search?q=<script>alert(1)</script> → sanitized, normal response', async ({
    request,
  }) => {
    const res = await request.get(
      `${API_BASE}/search?q=%3Cscript%3Ealert(1)%3C%2Fscript%3E`
    );
    expect(
      res.status() !== 500,
      'Server must not crash on XSS-like input'
    ).toBe(true);
    expect(
      res.status(),
      'Search with XSS-like query must return 2xx'
    ).toBe(200);
    const body = await res.json();
    expect(
      typeof body === 'object',
      'Response must be valid JSON object'
    ).toBe(true);
  });
});
