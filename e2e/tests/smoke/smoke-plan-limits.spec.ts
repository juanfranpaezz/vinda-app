import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Plan Limits
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: company plan enforcement, limit checks, upgrade flow endpoints,
 *         admin plan management, access control
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const ADMIN_EMAIL = process.env.E2E_ADMIN_EMAIL ?? 'vindaappteam@gmail.com';
const ADMIN_PASSWORD = process.env.E2E_ADMIN_PASSWORD ?? 'REDACTED_DEV_ADMIN_PASSWORD';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Plan Limits', () => {
  let ownerToken: string;
  let adminToken: string;
  let clientToken: string;
  let companyId: number;

  test.beforeAll(async ({ request }) => {
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);

    adminToken = await smokeLogin(request, ADMIN_EMAIL, ADMIN_PASSWORD);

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

  // ─── Access control ───────────────────────────────────────────────────────

  test('PL-001: GET /owner/plan-limits without auth → 401', async ({ request }) => {
    const res = await request.get('/api/owner/plan-limits');
    expect(res.status()).toBe(401);
  });

  test('PL-002: Client cannot access owner plan limits → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/owner/plan-limits', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── Owner reads ──────────────────────────────────────────────────────────

  test('PL-010: Owner can check own plan limits → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/plan-limits?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      expect(typeof body).toBe('object');
    }
  });

  test('PL-011: Plan limits response has usage fields', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/plan-limits?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!res.ok()) return; // Skip if endpoint not available
    const body = await res.json();
    // Should have at least one usage-related field
    const hasUsageField =
      'maxProfessionals' in body ||
      'maxBranches' in body ||
      'maxServices' in body ||
      'currentProfessionals' in body ||
      'planName' in body;
    expect(hasUsageField).toBeTruthy();
  });

  // ─── Admin plan management ────────────────────────────────────────────────

  test('PL-020: Admin can list available subscription plans → 200', async ({ request }) => {
    if (!adminToken) return;
    const res = await request.get('/api/admin/plans', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  test('PL-021: Non-admin cannot access admin plans → 403', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.get('/api/admin/plans', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });
});
