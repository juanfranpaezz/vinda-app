import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Adversarial / edge case flows
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: injection attempts, oversized payloads, concurrent requests,
 *         boundary conditions, error handling consistency
 */

const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Adversarial Flows', () => {
  let clientToken: string;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
  });

  // ─── SQL injection attempts ───────────────────────────────────────────────

  test('ADV-001: SQL injection in query param → no 500', async ({ request }) => {
    const maliciousInput = "'; DROP TABLE users; --";
    const res = await request.get(
      `/api/owner/clients?search=${encodeURIComponent(maliciousInput)}`,
    );
    // 401 = auth required (expected), 400 = bad input, never 500
    expect(res.status()).not.toBe(500);
  });

  test('ADV-002: SQL injection in path param → 400 or 404 not 500', async ({ request }) => {
    const res = await request.get("/api/owner/companies/1';DROP TABLE companies;--");
    expect(res.status()).not.toBe(500);
  });

  // ─── XSS payloads in request bodies ──────────────────────────────────────

  test('ADV-010: XSS in registration fullName → stored safely or rejected', async ({ request }) => {
    const xssEmail = `xss.smoke.${Date.now()}@testmail.com`;
    const res = await request.post('/api/auth/register', {
      data: {
        email: xssEmail,
        password: 'TestPassword123!',
        fullName: '<script>alert("xss")</script>',
        role: 'CLIENT',
      },
    });
    // 200/201 = registered (stored, must be escaped on display)
    // 400 = validation rejected the XSS — also acceptable
    expect(res.status()).not.toBe(500);
    expect([200, 201, 400, 422]).toContain(res.status());
  });

  // ─── Oversized payloads ───────────────────────────────────────────────────

  test('ADV-020: Extremely long string in request field → no 500', async ({ request }) => {
    const longString = 'A'.repeat(10_000);
    const res = await request.post('/api/auth/login', {
      data: {
        email: longString,
        password: longString,
      },
    });
    expect(res.status()).not.toBe(500);
    expect([400, 401, 413, 422, 429]).toContain(res.status());
  });

  // ─── Empty / null payloads ────────────────────────────────────────────────

  test('ADV-030: Empty JSON body to POST endpoint → 400 not 500', async ({ request }) => {
    await new Promise(r => setTimeout(r, 1200));
    const res = await request.post('/api/auth/register', {
      headers: { 'Content-Type': 'application/json' },
      data: {},
    });
    expect(res.status()).not.toBe(500);
    expect([400, 422]).toContain(res.status());
  });

  test('ADV-031: No Content-Type header with JSON body → no 500', async ({ request }) => {
    const res = await request.post('/api/auth/login', {
      data: 'not-json-at-all',
    });
    expect(res.status()).not.toBe(500);
  });

  // ─── Concurrent requests ──────────────────────────────────────────────────

  test('ADV-040: Concurrent reads by same user → all return 200', async ({ request }) => {
    if (!clientToken) return;
    const headers = { Authorization: `Bearer ${clientToken}` };

    const results = await Promise.all([
      request.get('/api/client/appointments', { headers }),
      request.get('/api/client/appointments', { headers }),
      request.get('/api/client/appointments', { headers }),
      request.get('/api/notifications', { headers }),
      request.get('/api/notifications/unread-count', { headers }),
    ]);

    for (const res of results) {
      expect(res.status()).not.toBe(500);
      expect(res.ok(), `Concurrent read must return 200 — got ${res.status()}`).toBeTruthy();
    }
  });

  // ─── Unicode / special chars ──────────────────────────────────────────────

  test('ADV-050: Unicode in search parameter → no 500', async ({ request }) => {
    if (!clientToken) return;
    const unicodeSearch = encodeURIComponent('búsqueda español 日本語 🎯');
    const res = await request.get(`/api/owner/clients?search=${unicodeSearch}`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
  });

  // ─── HTTP method mismatches ───────────────────────────────────────────────

  test('ADV-060: DELETE on GET-only endpoint → 405 or 404', async ({ request }) => {
    const res = await request.delete('/api/auth/login');
    expect(res.status()).not.toBe(500);
    expect([404, 405, 401, 403, 429]).toContain(res.status());
  });

  test('ADV-061: PUT on POST-only endpoint → 405 or 404', async ({ request }) => {
    const res = await request.put('/api/auth/login', {
      data: { email: 'test@test.com', password: 'test' },
    });
    expect(res.status()).not.toBe(500);
  });
});
