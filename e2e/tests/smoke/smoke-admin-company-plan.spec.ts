import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Admin Company Plan Management
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: AdminCompanyController — PUT /api/admin/companies/{id}/plan
 *
 * ADMIN-020: Change company plan — verify response shape
 * ADMIN-038: Invalid plan name → 400 not 500
 */

const ADMIN_EMAIL = process.env.E2E_ADMIN_EMAIL ?? 'vindaappteam@gmail.com';
const ADMIN_PASSWORD = process.env.E2E_ADMIN_PASSWORD ?? 'REDACTED_DEV_ADMIN_PASSWORD';
const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';

function isUnauthorized(status: number): boolean {
  return status === 401 || status === 403;
}

test.describe('smoke-admin-company-plan — AdminCompanyController /plan', () => {
  let adminToken: string;
  let ownerToken: string;
  let firstCompanyId: number;
  let originalPlan: string;

  test.beforeAll(async ({ request }) => {
    adminToken = await smokeLogin(request, ADMIN_EMAIL, ADMIN_PASSWORD);
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);

    // Discover first company + its current plan so we can restore it
    if (adminToken) {
      const res = await request.get('/api/admin/companies?size=5', {
        headers: { Authorization: `Bearer ${adminToken}` },
      });
      if (res.ok()) {
        const body = await res.json();
        const items: Array<{ id: number; plan?: string }> = body.content ?? body;
        if (Array.isArray(items) && items.length > 0) {
          firstCompanyId = items[0].id;
          originalPlan = items[0].plan ?? 'AGENDA';
        }
      }
    }
  });

  // ─── ADMIN-020: Change plan — happy path ─────────────────────────────────

  test('ADMIN-020: Change company plan returns updated company detail', async ({ request }) => {
    if (!firstCompanyId) {
      console.warn('ADMIN-020: No company available — skipping');
      return;
    }

    // Determine a target plan that differs from the current plan
    const targetPlan = originalPlan === 'ESTUDIO' ? 'NEGOCIO' : 'ESTUDIO';

    const res = await request.put(`/api/admin/companies/${firstCompanyId}/plan`, {
      headers: {
        Authorization: `Bearer ${adminToken}`,
        'Content-Type': 'application/json',
      },
      data: { plan: targetPlan },
    });

    expect(res.status(), `PUT /plan must return 200, got ${res.status()}`).toBe(200);
    const body = await res.json();
    expect(body, 'Response must have id field').toHaveProperty('id');
    expect(body.id).toBe(firstCompanyId);
    // The plan field may appear directly or nested — accept either shape
    const planInResponse: string | undefined = body.plan ?? body.subscriptionPlan;
    if (planInResponse !== undefined) {
      expect(planInResponse).toBe(targetPlan);
    }

    // Always restore original plan so subsequent test runs are deterministic
    await request.put(`/api/admin/companies/${firstCompanyId}/plan`, {
      headers: {
        Authorization: `Bearer ${adminToken}`,
        'Content-Type': 'application/json',
      },
      data: { plan: originalPlan },
    });
  });

  // ─── ADMIN-020b: Change plan on non-existent company → 404 ───────────────

  test('ADMIN-020b: Change plan for non-existent company → 404 not 500', async ({ request }) => {
    const res = await request.put('/api/admin/companies/999999999/plan', {
      headers: {
        Authorization: `Bearer ${adminToken}`,
        'Content-Type': 'application/json',
      },
      data: { plan: 'NEGOCIO' },
    });
    expect(res.status(), 'Non-existent company must not return 500').not.toBe(500);
    expect(
      res.status() === 404 || res.status() === 400,
      `Expected 404 or 400, got ${res.status()}`
    ).toBe(true);
  });

  // ─── ADMIN-038: Invalid plan name → 400 not 500 ──────────────────────────

  test('ADMIN-038: Invalid plan name → 400 not 500', async ({ request }) => {
    if (!firstCompanyId) {
      console.warn('ADMIN-038: No company available — skipping');
      return;
    }

    const res = await request.put(`/api/admin/companies/${firstCompanyId}/plan`, {
      headers: {
        Authorization: `Bearer ${adminToken}`,
        'Content-Type': 'application/json',
      },
      data: { plan: 'ULTRA_PREMIUM_INVALID' },
    });

    expect(res.status(), 'Invalid plan name must not return 500').not.toBe(500);
    expect(
      res.status() === 400 || res.status() === 422,
      `Expected 400/422 for invalid plan, got ${res.status()}`
    ).toBe(true);
  });

  // ─── ADMIN-038b: Missing plan field → 400 ────────────────────────────────

  test('ADMIN-038b: Missing plan field in body → 400 not 500', async ({ request }) => {
    if (!firstCompanyId) {
      console.warn('ADMIN-038b: No company available — skipping');
      return;
    }

    const res = await request.put(`/api/admin/companies/${firstCompanyId}/plan`, {
      headers: {
        Authorization: `Bearer ${adminToken}`,
        'Content-Type': 'application/json',
      },
      data: {},
    });

    expect(res.status(), 'Missing plan field must not return 500').not.toBe(500);
    expect(
      res.status() === 400 || res.status() === 422,
      `Expected 400/422 for missing plan, got ${res.status()}`
    ).toBe(true);
  });

  // ─── Access control ───────────────────────────────────────────────────────

  test('ADMIN-020c: Owner cannot change plan → 403', async ({ request }) => {
    if (!firstCompanyId) {
      console.warn('ADMIN-020c: No company available — skipping');
      return;
    }

    const res = await request.put(`/api/admin/companies/${firstCompanyId}/plan`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: { plan: 'ESTUDIO' },
    });

    expect(
      isUnauthorized(res.status()),
      `Owner must be denied PUT /plan (got ${res.status()})`
    ).toBe(true);
  });

  test('ADMIN-020d: Unauthenticated request → 401', async ({ request }) => {
    const res = await request.put('/api/admin/companies/1/plan', {
      headers: { 'Content-Type': 'application/json' },
      data: { plan: 'NEGOCIO' },
    });
    expect(res.status()).toBe(401);
  });
});
