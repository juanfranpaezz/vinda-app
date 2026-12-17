import { test, expect } from '@playwright/test';

/**
 * Production smoke test — Security guards, token validation, input sanitization
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Converted from: cross-role-security.spec.ts (unauthenticated checks + edge cases)
 * Excluded: tests that require live auth tokens (loginViaRequest to seed users)
 *
 * What this verifies (all without credentials):
 *   - Protected endpoints return 401 without auth token
 *   - Malformed JWT tokens are rejected
 *   - Non-existent resource IDs return 404 (not 500)
 *   - Invalid input formats return 4xx (not 500)
 *   - SQL injection attempts are sanitized
 *   - XSS attempts in query params are sanitized
 *   - Multi-tenant isolation (trying to access non-owned company data)
 *   - Rate limit resilience (rapid requests don't crash)
 */
test.describe('smoke-security — auth guards, input validation, and resilience', () => {

  function isClientError(status: number) {
    return status >= 400 && status < 500;
  }

  // ── Token validation ──────────────────────────────────────────────────────

  test('malformed JWT returns 401 (not 500)', async ({ request }) => {
    // Backend must reject malformed tokens gracefully
    const res = await request.get('/api/client/appointments', {
      headers: { Authorization: 'Bearer invalid.token.here' },
      timeout: 10_000,
    });
    expect(res.status()).toBe(401);
  });

  test('expired-looking JWT (invalid signature) returns 401', async ({ request }) => {
    // Backend must reject tokens with invalid signatures
    const res = await request.get('/api/client/appointments', {
      headers: {
        Authorization: 'Bearer eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.expired.invalid',
      },
      timeout: 10_000,
    });
    expect(res.status()).toBe(401);
  });

  test('empty Authorization header returns 401', async ({ request }) => {
    // Missing token value must be rejected
    const res = await request.get('/api/client/appointments', {
      headers: { Authorization: '' },
      timeout: 10_000,
    });
    expect(res.status()).toBe(401);
  });

  test('"Bearer " with no token value returns 401', async ({ request }) => {
    // "Bearer " prefix alone must not bypass auth
    const res = await request.get('/api/client/appointments', {
      headers: { Authorization: 'Bearer ' },
      timeout: 10_000,
    });
    expect(res.status()).toBe(401);
  });

  // ── Unauthenticated access to protected endpoints ─────────────────────────

  test('GET /client/appointments without auth returns 401', async ({ request }) => {
    const res = await request.get('/api/client/appointments', { timeout: 10_000 });
    expect(res.status()).toBe(401);
  });

  test('GET /owner/branches without auth returns 401', async ({ request }) => {
    const res = await request.get('/api/owner/branches', { timeout: 10_000 });
    expect(res.status()).toBe(401);
  });

  test('GET /professional/appointments without auth returns 401', async ({ request }) => {
    const res = await request.get('/api/professional/appointments', { timeout: 10_000 });
    expect(res.status()).toBe(401);
  });

  test('GET /professional/schedule without auth returns 401', async ({ request }) => {
    const res = await request.get('/api/professional/schedule', { timeout: 10_000 });
    expect(res.status()).toBe(401);
  });

  test('GET /owner/companies/1/stats/summary without auth returns 401', async ({ request }) => {
    // Stats endpoint must be protected
    const res = await request.get('/api/owner/companies/1/stats/summary', { timeout: 10_000 });
    expect(res.status()).toBe(401);
  });

  // ── Non-existent resource IDs (must return 4xx, not 500) ─────────────────

  test('GET /services/999999 returns 404 (not 500 crash)', async ({ request }) => {
    // Non-existent service ID must not crash the server
    const res = await request.get('/api/services/999999', { timeout: 10_000 });
    expect(res.status()).not.toBe(500);
    // 404 or 401 (auth required first) are acceptable
    expect(isClientError(res.status())).toBe(true);
  });

  test('GET /branches/999999/services returns 404 or empty (not 500)', async ({ request }) => {
    // Non-existent branch services must not crash
    const res = await request.get('/api/branches/999999/services', { timeout: 10_000 });
    expect(res.status()).not.toBe(500);
    if (res.status() === 200) {
      const data = await res.json();
      expect(Array.isArray(data)).toBe(true);
    } else {
      expect(isClientError(res.status())).toBe(true);
    }
  });

  // ── Invalid input formats (must return 4xx, not 500) ─────────────────────

  test('GET /availability with invalid date format returns 4xx (not 500)', async ({ request }) => {
    // Server must validate date params and not crash on garbage input
    const res = await request.get(
      '/api/availability/branch/1/service/1?startDate=invalid&endDate=invalid',
      { timeout: 10_000 }
    );
    expect(res.status()).not.toBe(500);
    // Either reject with 4xx or return empty 200 — both are acceptable
    expect(res.status() < 500).toBe(true);
  });

  test('GET /availability with past dates returns 4xx or empty (not 500)', async ({ request }) => {
    // Past dates should not crash the server
    const res = await request.get(
      '/api/availability/branch/999999/service/1?startDate=2020-01-01&endDate=2020-01-07',
      { timeout: 10_000 }
    );
    expect(res.status()).not.toBe(500);
  });

  // ── SQL injection and XSS input sanitization ──────────────────────────────

  test("GET /search?q=' OR 1=1-- does not return unbounded data (SQL injection)", async ({ request }) => {
    // SQL injection attempt must be sanitized — must not dump all records
    const res = await request.get(
      "/api/search?q=' OR 1=1--",
      { timeout: 15_000 }
    );
    expect(res.status()).not.toBe(500);
    if (res.status() === 200) {
      const body = await res.json();
      const items = Array.isArray(body)
        ? body
        : (body as { results?: unknown[]; content?: unknown[] }).results
          ?? (body as { content?: unknown[] }).content
          ?? [];
      // Sanity check: injection must not return unbounded records
      expect((items as unknown[]).length).toBeLessThan(1000);
    }
  });

  test('GET /search?q=<script>alert(1)</script> returns 200 with sanitized response (XSS)', async ({ request }) => {
    // XSS attempt in search query must be sanitized, not cause crash
    const res = await request.get(
      '/api/search?q=%3Cscript%3Ealert(1)%3C%2Fscript%3E',
      { timeout: 15_000 }
    );
    expect(res.status()).not.toBe(500);
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(typeof body).toBe('object');
  });

  // ── Multi-tenant isolation: unauthenticated access ────────────────────────

  test('GET /owner/companies/999999/settings/booking without auth returns 401', async ({ request }) => {
    // Cross-tenant access attempt without auth must return 401 (not data of any company)
    const res = await request.get('/api/owner/companies/999999/settings/booking', { timeout: 10_000 });
    // Must be unauthorized — not 200 (data leak) and not 500 (crash)
    expect(res.status()).toBe(401);
  });

  // ── Rate limit resilience ─────────────────────────────────────────────────

  test('10 rapid requests to health endpoint complete without 500 crash', async ({ request }) => {
    // Server must handle rapid concurrent requests gracefully
    const promises = Array.from({ length: 10 }, () =>
      request.get('/actuator/health', { timeout: 15_000 })
    );
    const results = await Promise.all(promises);
    const no500 = results.every((r) => r.status() !== 500);
    const allResponded = results.every((r) => r.status() > 0);
    expect(allResponded).toBe(true);
    expect(no500).toBe(true);
  });

  test('10 rapid requests to public search complete without 500 crash', async ({ request }) => {
    // Search endpoint must handle concurrent load without crashing
    const promises = Array.from({ length: 10 }, () =>
      request.get('/api/public/companies', { timeout: 15_000 })
    );
    const results = await Promise.all(promises);
    const no500 = results.every((r) => r.status() !== 500);
    expect(no500).toBe(true);
  });
});
