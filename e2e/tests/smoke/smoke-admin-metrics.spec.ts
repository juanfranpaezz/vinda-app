import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Admin Metrics & Search
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 *   AdminMetricsController — GET /api/admin/metrics
 *   AdminSearchController  — GET /api/admin/search
 *
 * ADMIN-028: GET /api/admin/metrics — basic response shape
 * ADMIN-029: GET /api/admin/search (empty query)
 */

const ADMIN_EMAIL = process.env.E2E_ADMIN_EMAIL ?? 'vindaappteam@gmail.com';
const ADMIN_PASSWORD = process.env.E2E_ADMIN_PASSWORD ?? 'REDACTED_DEV_ADMIN_PASSWORD';
const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';

function isUnauthorized(status: number): boolean {
  return status === 401 || status === 403;
}

test.describe('smoke-admin-metrics — AdminMetricsController + AdminSearchController', () => {
  let adminToken: string;
  let ownerToken: string;

  test.beforeAll(async ({ request }) => {
    adminToken = await smokeLogin(request, ADMIN_EMAIL, ADMIN_PASSWORD);
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);
  });

  // ─── ADMIN-028: GET /admin/metrics ───────────────────────────────────────

  test('ADMIN-028: GET /admin/metrics returns 200 with object body', async ({ request }) => {
    const res = await request.get('/api/admin/metrics', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });

    expect(res.status(), `GET /admin/metrics must return 200, got ${res.status()}`).toBe(200);
    const body = await res.json();
    expect(typeof body, 'Metrics response must be an object').toBe('object');
    expect(body, 'Metrics response must not be null').not.toBeNull();
  });

  test('ADMIN-028b: Metrics response is non-empty object', async ({ request }) => {
    const res = await request.get('/api/admin/metrics', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    // Should have at least one key — a completely empty {} would indicate a bug
    expect(
      Object.keys(body as Record<string, unknown>).length,
      'Metrics must have at least one field'
    ).toBeGreaterThan(0);
  });

  test('ADMIN-028c: Concurrent calls to /admin/metrics succeed', async ({ request }) => {
    const headers = { Authorization: `Bearer ${adminToken}` };
    const [r1, r2] = await Promise.all([
      request.get('/api/admin/metrics', { headers }),
      request.get('/api/admin/metrics', { headers }),
    ]);
    expect(r1.status()).toBe(200);
    expect(r2.status()).toBe(200);
  });

  // ─── Access control — metrics ─────────────────────────────────────────────

  test('ADMIN-028d: Owner cannot access /admin/metrics → 403', async ({ request }) => {
    const res = await request.get('/api/admin/metrics', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(
      isUnauthorized(res.status()),
      `Owner must be denied /admin/metrics (got ${res.status()})`
    ).toBe(true);
  });

  test('ADMIN-028e: Unauthenticated request to /admin/metrics → 401', async ({ request }) => {
    const res = await request.get('/api/admin/metrics');
    expect(res.status()).toBe(401);
  });

  test('ADMIN-028f: Invalid JWT on /admin/metrics → 401', async ({ request }) => {
    const res = await request.get('/api/admin/metrics', {
      headers: { Authorization: 'Bearer not.a.real.jwt' },
    });
    expect(res.status()).toBe(401);
  });

  // ─── ADMIN-029: GET /admin/search (empty query) ───────────────────────────

  test('ADMIN-029: GET /admin/search with no query returns 200', async ({ request }) => {
    const res = await request.get('/api/admin/search', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });

    expect(res.status(), `GET /admin/search must return 200, got ${res.status()}`).toBe(200);
    const body = await res.json();
    expect(typeof body, 'Search response must be an object').toBe('object');
    expect(body).not.toBeNull();
  });

  test('ADMIN-029b: GET /admin/search with empty q= param returns 200', async ({ request }) => {
    const res = await request.get('/api/admin/search?q=', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });

    expect(res.status(), `GET /admin/search?q= must return 200, got ${res.status()}`).toBe(200);
    const body = await res.json();
    expect(typeof body).toBe('object');
  });

  test('ADMIN-029c: GET /admin/search?q=test returns 200', async ({ request }) => {
    const res = await request.get('/api/admin/search?q=test', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });

    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(typeof body).toBe('object');
  });

  test('ADMIN-029d: Search handles special characters without 500', async ({ request }) => {
    const res = await request.get(`/api/admin/search?q=${encodeURIComponent("'; DROP TABLE --")}`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status(), 'SQL-injection-like query must not return 500').not.toBe(500);
    expect(res.status()).toBe(200);
  });

  // ─── Access control — search ──────────────────────────────────────────────

  test('ADMIN-029e: Owner cannot access /admin/search → 403', async ({ request }) => {
    const res = await request.get('/api/admin/search', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(
      isUnauthorized(res.status()),
      `Owner must be denied /admin/search (got ${res.status()})`
    ).toBe(true);
  });

  test('ADMIN-029f: Unauthenticated request to /admin/search → 401', async ({ request }) => {
    const res = await request.get('/api/admin/search');
    expect(res.status()).toBe(401);
  });
});
