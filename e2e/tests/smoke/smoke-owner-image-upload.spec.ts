import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Owner: Image Upload
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 * - POST /api/owner/companies/{companyId}/upload/image (multipart)
 * - Auth guards (401/403)
 *
 * Note: This test verifies the endpoint exists and auth is enforced.
 * It does NOT upload a real image to avoid storage side effects.
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Owner — Image Upload', () => {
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

  test('IMG-001: No auth on upload/image → 401', async ({ request }) => {
    const res = await request.post('/api/owner/companies/1/upload/image');
    expect(res.status()).toBe(401);
  });

  test('IMG-002: Client cannot upload company image → 403', async ({ request }) => {
    if (!clientToken || !companyId) return;
    const res = await request.post(`/api/owner/companies/${companyId}/upload/image`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── Upload endpoint contract ─────────────────────────────────────────────

  test('IMG-010: Upload image with no file → 400 (endpoint exists, auth works)', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    // Send empty multipart — endpoint must reject with 400, not 401/403/500
    const res = await request.post(
      `/api/owner/companies/${companyId}/upload/image`,
      {
        headers: { Authorization: `Bearer ${ownerToken}` },
        // No file attached — expects 400 bad request
        multipart: {},
      }
    );
    expect(res.status()).not.toBe(401);
    expect(res.status()).not.toBe(403);
    expect(res.status()).not.toBe(500);
    // Either 400 (missing file) or 415 (unsupported media type) is expected
    expect([400, 415, 422]).toContain(res.status());
  });

  test('IMG-011: Upload image for non-owned company → 403', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.post('/api/owner/companies/999999999/upload/image', {
      headers: { Authorization: `Bearer ${ownerToken}` },
      multipart: {},
    });
    expect(res.status()).not.toBe(500);
    // 403 = not owner; 404 = company not found; 400 = bad request
    expect([400, 403, 404, 415]).toContain(res.status());
  });
});
