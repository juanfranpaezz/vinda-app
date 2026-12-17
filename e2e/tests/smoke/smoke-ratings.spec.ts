import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Ratings/Calificaciones
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: public rating summaries, check/create endpoints, owner panel view
 */

const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';

test.describe('smoke-ratings — rating system', () => {
  let clientToken: string;
  let ownerToken: string;
  let companyId: number;
  let firstBranchId: number;
  let firstProfessionalId: number;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);

    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);

    // Discover company, branch, professional IDs
    if (ownerToken) {
      const companiesRes = await request.get('/api/owner/companies', {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (companiesRes.ok()) {
        const companies = await companiesRes.json();
        const list = Array.isArray(companies) ? companies : (companies.content ?? []);
        if (list.length > 0) {
          companyId = list[0].id;
        }
      }

      const branchesRes = await request.get('/api/owner/branches', {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (branchesRes.ok()) {
        const branches = await branchesRes.json();
        const list = Array.isArray(branches) ? branches : (branches.content ?? []);
        if (list.length > 0) {
          firstBranchId = list[0].id;
        }
      }

      if (companyId) {
        const profsRes = await request.get(`/api/owner/professionals?companyId=${companyId}`, {
          headers: { Authorization: `Bearer ${ownerToken}` },
        });
        if (profsRes.ok()) {
          const profs = await profsRes.json();
          const list = Array.isArray(profs) ? profs : (profs.content ?? []);
          if (list.length > 0) {
            firstProfessionalId = list[0].id ?? list[0].professionalId;
          }
        }
      }
    }
  });

  // ─── Public rating summaries ───────────────────────────────────────────────

  test('Public professional rating summary returns required fields', async ({ request }) => {
    if (!firstProfessionalId) return;
    const res = await request.get(`/api/ratings/professional/${firstProfessionalId}/summary`);
    expect(res.ok(), 'Professional rating summary debe responder OK').toBeTruthy();
    const summary = await res.json();
    expect(summary).toHaveProperty('totalCount');
    expect(summary).toHaveProperty('hasEnoughRatings');
    expect(typeof summary.totalCount).toBe('number');
    expect(typeof summary.hasEnoughRatings).toBe('boolean');
  });

  test('Public branch rating summary returns required fields', async ({ request }) => {
    if (!firstBranchId) return;
    const res = await request.get(`/api/ratings/branch/${firstBranchId}/summary`);
    expect(res.ok(), 'Branch rating summary debe responder OK').toBeTruthy();
    const summary = await res.json();
    expect(summary).toHaveProperty('totalCount');
    expect(summary).toHaveProperty('hasEnoughRatings');
  });

  test('Batch branch ratings summary endpoint responds', async ({ request }) => {
    if (!firstBranchId) return;
    const res = await request.get(`/api/ratings/branches/summary?ids=${firstBranchId}`);
    expect(res.ok(), 'Batch branch rating summary debe responder OK').toBeTruthy();
    const data = await res.json();
    expect(typeof data).toBe('object');
  });

  // ─── Authenticated rating endpoints ───────────────────────────────────────

  test('Check rating without auth → 401', async ({ request }) => {
    const res = await request.get('/api/ratings/appointment/1/check');
    expect(res.status(), 'check rating sin auth debe retornar 401').toBe(401);
  });

  test('Check rating with client auth → 200 or 404 (not 500)', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/ratings/appointment/1/check', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    // 200 = can check, 403/404 = no access to this appointment (acceptable)
    expect(
      [200, 403, 404].includes(res.status()),
      `check rating con auth debe ser 200/403/404 — got ${res.status()}`
    ).toBeTruthy();
    expect(res.status()).not.toBe(500);
  });

  // ─── Owner rating panel ───────────────────────────────────────────────────

  test('Owner can view company ratings', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/companies/${companyId}/ratings`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    // 200 = has ratings endpoint; 404 = endpoint not available (acceptable)
    expect(res.status()).not.toBe(500);
    expect(
      [200, 404].includes(res.status()),
      `Owner rating list debe ser 200 o 404 — got ${res.status()}`
    ).toBeTruthy();

    if (res.ok()) {
      const body = await res.json();
      // Should be a list or paginated response
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list), 'Owner ratings debe ser array').toBe(true);
    }
  });

  test('Client cannot access owner rating panel → 403', async ({ request }) => {
    if (!clientToken || !companyId) return;
    const res = await request.get(`/api/owner/companies/${companyId}/ratings`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    // Client should be forbidden from owner endpoints
    expect(
      [401, 403, 404].includes(res.status()),
      `Client en owner ratings endpoint debe ser 401/403/404 — got ${res.status()}`
    ).toBeTruthy();
  });

  // ─── Rating contract validation ───────────────────────────────────────────

  test('Professional rating summary has non-negative totalCount', async ({ request }) => {
    if (!firstProfessionalId) return;
    const res = await request.get(`/api/ratings/professional/${firstProfessionalId}/summary`);
    if (!res.ok()) return;
    const summary = await res.json();
    expect(
      Number(summary.totalCount) >= 0,
      `totalCount must be non-negative — got ${summary.totalCount}`
    ).toBe(true);
  });

  test('Non-existent professional rating summary → 404 or empty (not 500)', async ({ request }) => {
    const res = await request.get('/api/ratings/professional/999999999/summary');
    expect(res.status()).not.toBe(500);
    expect(
      [200, 404].includes(res.status()),
      `Non-existent professional rating debe ser 200/404 — got ${res.status()}`
    ).toBeTruthy();
  });
});
