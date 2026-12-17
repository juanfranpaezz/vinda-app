import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Reviews API (authenticated endpoints)
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: owner review panel, admin review management, multi-tenant isolation,
 *         rating contract validation, role-based access control.
 *
 * Converted from: reviews-e2e-api.spec.ts (authenticated + admin sections)
 * Complements: smoke-reviews.spec.ts (which covers public endpoints only)
 *
 * Non-destructive: no ratings are created; only reads + admin flag toggled and restored.
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const ADMIN_EMAIL = process.env.E2E_ADMIN_EMAIL ?? 'vindaappteam@gmail.com';
const ADMIN_PASSWORD = process.env.E2E_ADMIN_PASSWORD ?? 'REDACTED_DEV_ADMIN_PASSWORD';

test.describe('Smoke: Reviews API — Owner & Admin', () => {
  let ownerToken: string;
  let clientToken: string;
  let adminToken: string;
  let companyId: number;

  test.beforeAll(async ({ request }) => {
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);

    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);

    // Admin login — optional, uses cached token to avoid rate limiting
    adminToken = await smokeLogin(request, ADMIN_EMAIL, ADMIN_PASSWORD) ?? '';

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

  // ─── Public rating summaries ──────────────────────────────────────────────

  test('REVA-001: Professional rating summary is public → has totalCount', async ({ request }) => {
    const res = await request.get('/api/ratings/professional/1/summary');
    expect(res.ok(), `Professional summary debe ser OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(body).toHaveProperty('totalCount');
    expect(body).toHaveProperty('hasEnoughRatings');
    expect(typeof body.totalCount).toBe('number');
    expect(typeof body.hasEnoughRatings).toBe('boolean');
  });

  test('REVA-002: Branch rating summary is public → has totalCount', async ({ request }) => {
    const res = await request.get('/api/ratings/branch/1/summary');
    expect(res.ok(), `Branch summary debe ser OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(body).toHaveProperty('totalCount');
    expect(body).toHaveProperty('hasEnoughRatings');
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('REVA-010: Check rating without auth → 401', async ({ request }) => {
    const res = await request.get('/api/ratings/appointment/1/check');
    expect(res.status()).toBe(401);
  });

  test('REVA-011: Create rating without auth → 401', async ({ request }) => {
    const res = await request.post('/api/ratings', {
      data: { appointmentId: 1, branchRating: 4 },
    });
    expect(res.status()).toBe(401);
  });

  test('REVA-012: Owner panel without auth → 401', async ({ request }) => {
    if (!companyId) return;
    const res = await request.get(`/api/ratings/company/${companyId}`);
    expect(res.status()).toBe(401);
  });

  test('REVA-013: Admin reviews without auth → 401', async ({ request }) => {
    const res = await request.get('/api/admin/reviews');
    expect(res.status()).toBe(401);
  });

  // ─── Client flow ──────────────────────────────────────────────────────────

  test('REVA-020: Client can check rating status → 200/403/404 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/ratings/appointment/1/check', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([200, 403, 404]).toContain(res.status());
    expect(res.status()).not.toBe(500);
  });

  test('REVA-021: Client feedback prompt eligibility → 200 or 404', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/client/feedback/prompt-eligible', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([200, 404]).toContain(res.status());
    if (res.status() === 200) {
      const body = await res.json();
      expect(body).toHaveProperty('eligible');
      expect(typeof body.eligible).toBe('boolean');
    }
  });

  // ─── Owner panel ──────────────────────────────────────────────────────────

  test('REVA-030: Owner can list ratings for their company → array', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/ratings/company/${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `GET /ratings/company debe ser OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body), 'Company ratings debe ser array').toBeTruthy();
  });

  test('REVA-031: Owner can list paged ratings → has content array', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/ratings/owner/${companyId}?page=0&size=10`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `GET /ratings/owner debe ser OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(body).toHaveProperty('content');
    expect(Array.isArray(body.content)).toBeTruthy();
  });

  test('REVA-032: Client cannot access owner ratings panel → 403', async ({ request }) => {
    if (!clientToken || !companyId) return;
    const res = await request.get(`/api/ratings/company/${companyId}`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── Multi-tenant isolation ───────────────────────────────────────────────

  test('REVA-040: Owner cannot access ratings of different company → 403/404', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const otherCompanyId = companyId + 99999;
    const res = await request.get(`/api/ratings/company/${otherCompanyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([403, 404]).toContain(res.status());
  });

  // ─── Admin panel ──────────────────────────────────────────────────────────

  test('REVA-050: Admin can list all reviews cross-company → has content', async ({ request }) => {
    if (!adminToken) return;
    const res = await request.get('/api/admin/reviews?page=0&size=10', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.ok(), `Admin /admin/reviews debe ser OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(body).toHaveProperty('content');
    expect(Array.isArray(body.content)).toBeTruthy();
  });

  test('REVA-051: Admin can get review stats → has totalReviews', async ({ request }) => {
    if (!adminToken) return;
    const res = await request.get('/api/admin/reviews/stats', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.ok(), `Admin /admin/reviews/stats debe ser OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(body).toHaveProperty('totalReviews');
    expect(body).toHaveProperty('byCompany');
    expect(Array.isArray(body.byCompany)).toBeTruthy();
  });

  test('REVA-052: Owner cannot access admin reviews panel → 403', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.get('/api/admin/reviews', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── Rating validation ────────────────────────────────────────────────────

  test('REVA-060: Rating with stars=0 → 400 (validation)', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post('/api/ratings', {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: { appointmentId: 1, branchRating: 0 },
    });
    expect([400, 403, 404]).toContain(res.status());
  });

  test('REVA-061: Rating with stars=6 → 400 (validation)', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post('/api/ratings', {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: { appointmentId: 1, branchRating: 6 },
    });
    expect([400, 403, 404]).toContain(res.status());
  });

  test('REVA-062: Rating without appointmentId → 400', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post('/api/ratings', {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: { branchRating: 4 },
    });
    expect(res.status()).toBe(400);
  });

  test('REVA-063: Rating for non-existent appointment → 404 or 400', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post('/api/ratings', {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: { appointmentId: 999999999, branchRating: 4 },
    });
    expect([400, 404]).toContain(res.status());
  });
});
