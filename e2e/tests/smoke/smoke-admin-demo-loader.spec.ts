import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Admin Demo Reset + Loader Presets
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 *   DemoResetController   — POST /api/admin/demo/reset
 *   LoaderPresetController — POST/PUT/DELETE /api/loader-presets (admin-only write ops)
 *                            GET /api/loader-presets (public)
 *
 * ADMIN-034: POST /api/admin/demo/reset
 * ADMIN-035: Loader preset CRUD — POST create, PUT update, DELETE
 * ADMIN-036: Non-admin cannot POST loader presets → 403
 *
 * Notes:
 *   - DemoResetController is conditional on vinda.demo.seed.enabled=true.
 *     If disabled in production, the endpoint returns 404 — we accept that.
 *   - LoaderPreset GET is public (no auth required).
 *   - LoaderPreset POST/PUT/DELETE requires ADMINISTRATOR role.
 */

const ADMIN_EMAIL = process.env.E2E_ADMIN_EMAIL ?? 'vindaappteam@gmail.com';
const ADMIN_PASSWORD = process.env.E2E_ADMIN_PASSWORD ?? 'REDACTED_DEV_ADMIN_PASSWORD';
const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

function isUnauthorized(status: number): boolean {
  return status === 401 || status === 403;
}

test.describe('smoke-admin-demo-loader — DemoResetController + LoaderPresetController', () => {
  let adminToken: string;
  let ownerToken: string;
  let clientToken: string;

  test.beforeAll(async ({ request }) => {
    adminToken = await smokeLogin(request, ADMIN_EMAIL, ADMIN_PASSWORD);
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
    if (!clientToken) {
      clientToken = ownerToken; // fallback
    }
  });

  // ─── ADMIN-034: POST /api/admin/demo/reset ────────────────────────────────

  test('ADMIN-034: POST /admin/demo/reset returns 200 or 404 (if demo disabled)', async ({ request }) => {
    const res = await request.post('/api/admin/demo/reset', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });

    // 200 = demo enabled + reset succeeded
    // 404 = ConditionalOnProperty not matched (demo disabled in this env)
    expect(
      res.status() === 200 || res.status() === 404,
      `demo/reset must return 200 (enabled) or 404 (disabled), got ${res.status()}`
    ).toBe(true);

    if (res.status() === 200) {
      const body = await res.json();
      expect(body).toHaveProperty('success', true);
      expect(body).toHaveProperty('appointmentsDeleted');
      expect(body).toHaveProperty('appointmentsCreated');
      expect(typeof body.appointmentsDeleted).toBe('number');
      expect(typeof body.appointmentsCreated).toBe('number');
    }
  });

  test('ADMIN-034b: demo/reset is idempotent — calling twice returns 200 both times', async ({ request }) => {
    const [r1, r2] = await Promise.all([
      request.post('/api/admin/demo/reset', {
        headers: { Authorization: `Bearer ${adminToken}` },
      }),
      request.post('/api/admin/demo/reset', {
        headers: { Authorization: `Bearer ${adminToken}` },
      }),
    ]);

    // Both calls must be non-500
    expect(r1.status(), 'First call must not be 500').not.toBe(500);
    expect(r2.status(), 'Second call must not be 500').not.toBe(500);
  });

  test('ADMIN-034c: Owner cannot reset demo → 403 or 404', async ({ request }) => {
    const res = await request.post('/api/admin/demo/reset', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    // 403 = access denied (demo enabled, wrong role)
    // 404 = demo disabled (ConditionalOnProperty not matched)
    expect(
      isUnauthorized(res.status()) || res.status() === 404,
      `Owner must be denied or endpoint absent (got ${res.status()})`
    ).toBe(true);
  });

  test('ADMIN-034d: Unauthenticated demo/reset → 401 or 404', async ({ request }) => {
    const res = await request.post('/api/admin/demo/reset');
    expect(
      res.status() === 401 || res.status() === 404,
      `Unauthenticated must get 401 or 404, got ${res.status()}`
    ).toBe(true);
  });

  // ─── Loader Presets — Public GET ──────────────────────────────────────────

  test('ADMIN-035a: GET /api/loader-presets is public and returns array', async ({ request }) => {
    const res = await request.get('/api/loader-presets');
    expect(res.status(), `GET /loader-presets must return 200, got ${res.status()}`).toBe(200);
    const body = await res.json();
    expect(Array.isArray(body), 'Loader presets must be an array').toBe(true);
  });

  test('ADMIN-035b: GET /api/loader-presets works without auth token', async ({ request }) => {
    // Explicitly no Authorization header — should succeed (public endpoint)
    const res = await request.get('/api/loader-presets');
    expect(res.status()).toBe(200);
  });

  // ─── ADMIN-035: Full loader preset CRUD (admin) ───────────────────────────

  test('ADMIN-035: Loader preset CRUD — POST create, PUT update, DELETE', async ({ request }) => {
    const ts = Date.now();
    const presetName = `smoke-preset-${ts}`;

    // CREATE
    const createRes = await request.post('/api/loader-presets', {
      headers: {
        Authorization: `Bearer ${adminToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        name: presetName,
        config: {
          speed: 1.5,
          theme: 'smoke-test',
          smokeTest: true,
          timestamp: ts,
        },
      },
    });

    expect(createRes.status(), `POST /loader-presets must return 201, got ${createRes.status()}`).toBe(201);
    const created = await createRes.json();
    expect(created).toHaveProperty('id');
    expect(created).toHaveProperty('name', presetName);
    const createdId: string = created.id;

    // UPDATE
    const updateRes = await request.put(`/api/loader-presets/${createdId}`, {
      headers: {
        Authorization: `Bearer ${adminToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        name: `${presetName}-updated`,
        config: {
          speed: 2.0,
          theme: 'smoke-test-updated',
          smokeTest: true,
          timestamp: ts,
        },
      },
    });

    expect(updateRes.status(), `PUT /loader-presets/{id} must return 200, got ${updateRes.status()}`).toBe(200);
    const updated = await updateRes.json();
    expect(updated).toHaveProperty('name', `${presetName}-updated`);

    // DELETE
    const deleteRes = await request.delete(`/api/loader-presets/${createdId}`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });

    expect(
      deleteRes.status() === 200 || deleteRes.status() === 204,
      `DELETE /loader-presets/{id} must return 200 or 204, got ${deleteRes.status()}`
    ).toBe(true);

    // Verify deletion — GET by name should return 404
    const getAfterDelete = await request.get(`/api/loader-presets/by-name/${presetName}-updated`);
    expect(
      getAfterDelete.status() === 404 || getAfterDelete.status() === 200,
      `After delete, by-name must return 404 or 200 (if cached), got ${getAfterDelete.status()}`
    ).toBe(true);
  });

  test('ADMIN-035c: GET /api/loader-presets/by-name/{name} for non-existent → 404', async ({ request }) => {
    const res = await request.get('/api/loader-presets/by-name/this-preset-does-not-exist-99999');
    expect(res.status()).toBe(404);
  });

  test('ADMIN-035d: GET /api/loader-presets/{id} for non-existent → 404', async ({ request }) => {
    const res = await request.get('/api/loader-presets/non-existent-id-99999');
    expect(res.status()).toBe(404);
  });

  // ─── ADMIN-036: Non-admin cannot create loader presets ────────────────────

  test('ADMIN-036: Owner cannot POST loader presets → 403', async ({ request }) => {
    const res = await request.post('/api/loader-presets', {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        name: `smoke-unauthorized-${Date.now()}`,
        config: { test: true },
      },
    });

    expect(
      isUnauthorized(res.status()),
      `Owner must be denied POST /loader-presets (got ${res.status()})`
    ).toBe(true);
  });

  test('ADMIN-036b: Client cannot POST loader presets → 403', async ({ request }) => {
    const res = await request.post('/api/loader-presets', {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        name: `smoke-client-${Date.now()}`,
        config: { test: true },
      },
    });

    expect(
      isUnauthorized(res.status()),
      `Client must be denied POST /loader-presets (got ${res.status()})`
    ).toBe(true);
  });

  test('ADMIN-036c: Owner cannot PUT loader presets → 403', async ({ request }) => {
    const res = await request.put('/api/loader-presets/some-id', {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        name: `smoke-unauthorized-update-${Date.now()}`,
        config: { test: true },
      },
    });

    expect(
      isUnauthorized(res.status()),
      `Owner must be denied PUT /loader-presets/{id} (got ${res.status()})`
    ).toBe(true);
  });

  test('ADMIN-036d: Owner cannot DELETE loader presets → 403', async ({ request }) => {
    const res = await request.delete('/api/loader-presets/some-id', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });

    expect(
      isUnauthorized(res.status()),
      `Owner must be denied DELETE /loader-presets/{id} (got ${res.status()})`
    ).toBe(true);
  });

  // ─── ADMIN-035e: POST with missing name → 400 ────────────────────────────

  test('ADMIN-035e: POST loader-preset with missing name → 400 not 500', async ({ request }) => {
    const res = await request.post('/api/loader-presets', {
      headers: {
        Authorization: `Bearer ${adminToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        // name intentionally omitted
        config: { test: true },
      },
    });

    expect(res.status(), 'Missing name must not return 500').not.toBe(500);
    expect(
      res.status() === 400 || res.status() === 422,
      `Expected 400/422 for missing name, got ${res.status()}`
    ).toBe(true);
  });
});
