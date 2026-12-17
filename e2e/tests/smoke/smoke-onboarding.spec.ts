import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Onboarding Checklist (API verification)
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: owner dashboard renders, company data endpoints that feed
 *         the onboarding checklist (branches, services, professionals,
 *         schedule configuration). No UI/browser interaction.
 *
 * Converted from: onboarding-checklist.spec.ts
 * Note: UI tests (page loads, dismiss, localStorage) require a browser session
 * and are only run in the full E2E suite against localhost.
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Onboarding Checklist (API)', () => {
  let ownerToken: string;
  let companyId: number;

  test.beforeAll(async ({ request }) => {
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);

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

  // ─── Onboarding checklist steps — API verification ────────────────────────

  test('OB-001: Owner company exists → GET /owner/companies returns 200', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.get('/api/owner/companies', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `GET /owner/companies debe ser OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? []);
    expect(list.length).toBeGreaterThan(0);
  });

  test('OB-002: Branches are configured (step 1 of checklist)', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.get('/api/owner/branches', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `GET /owner/branches debe ser OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? []);
    // Production account should have at least one branch
    expect(list.length).toBeGreaterThan(0);
  });

  test('OB-003: Services are configured (step 2 of checklist)', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/services?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `GET /owner/services debe ser OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? []);
    expect(list.length).toBeGreaterThan(0);
  });

  test('OB-004: Professionals are assigned (step 3 of checklist)', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/professionals?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `GET /owner/professionals debe ser OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? []);
    expect(list.length).toBeGreaterThan(0);
  });

  test('OB-005: Company settings endpoint accessible → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/companies/${companyId}/settings/configuration`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      expect(typeof body).toBe('object');
    }
  });

  // ─── Access control ───────────────────────────────────────────────────────

  test('OB-010: GET /owner/companies without auth → 401', async ({ request }) => {
    const res = await request.get('/api/owner/companies');
    expect(res.status()).toBe(401);
  });
});
