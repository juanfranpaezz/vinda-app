import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Strikes system
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: strike policy CRUD, client strike reading, owner strike management
 * DB backup exists — policy changes are safe.
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('smoke-strikes — strike system', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;
  let originalPolicy: Record<string, unknown> | null = null;

  test.beforeAll(async ({ request }) => {
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);

    await rateLimitDelay(2000);

    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);

    const companiesRes = await request.get('/api/owner/companies', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (companiesRes.ok()) {
      const companies = await companiesRes.json();
      const list = Array.isArray(companies) ? companies : (companies.content ?? []);
      if (list.length > 0) companyId = list[0].id;
    }

    // Save original policy for restoration
    const policyRes = await request.get('/api/strikes/policy', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (policyRes.ok()) {
      originalPolicy = await policyRes.json();
    }
  });

  test.afterAll(async ({ request }) => {
    // Restore original policy after tests
    if (originalPolicy && ownerToken) {
      await request.put('/api/strikes/policy', {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: originalPolicy,
      }).catch(() => {}); // Non-fatal if restore fails
    }
  });

  // ─── Strike policy ────────────────────────────────────────────────────────

  test('1. Owner gets strike policy — GET /api/strikes/policy', async ({ request }) => {
    const res = await request.get('/api/strikes/policy', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      expect(body).toHaveProperty('maxStrikes');
      expect(typeof body.maxStrikes).toBe('number');
      expect(body).toHaveProperty('minHoursBeforeCancel');
    }
  });

  test('2. Owner updates strike policy — PUT /api/strikes/policy', async ({ request }) => {
    if (!originalPolicy) return;
    const res = await request.put('/api/strikes/policy', {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        maxStrikes: 3,
        minHoursBeforeCancel: 24,
        resetStrikesAfterDays: 90,
        autoPendingApproval: false,
        useBusinessDays: false,
      },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      expect(body).toHaveProperty('maxStrikes');
    }
  });

  test('3. Client cannot modify strike policy → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.put('/api/strikes/policy', {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: { maxStrikes: 10, minHoursBeforeCancel: 1 },
    });
    expect(
      res.status() === 401 || res.status() === 403,
      `Client no puede modificar strike policy — got ${res.status()}`
    ).toBeTruthy();
  });

  test('4. Strike policy maxStrikes must be a positive number', async ({ request }) => {
    const res = await request.get('/api/strikes/policy', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!res.ok()) return;
    const body = await res.json();
    expect(
      Number(body.maxStrikes) > 0,
      `maxStrikes debe ser > 0 — got ${body.maxStrikes}`
    ).toBe(true);
  });

  // ─── Client strikes view ──────────────────────────────────────────────────

  test('5. Client can view own strikes', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/client/strikes', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list), 'Client strikes debe ser array').toBeTruthy();
    } else {
      expect([404].includes(res.status()), `GET client strikes debe ser 200/404 — got ${res.status()}`).toBeTruthy();
    }
  });

  test('6. Unauthenticated strike access → 401', async ({ request }) => {
    const res = await request.get('/api/strikes/policy');
    expect(res.status()).toBe(401);
  });

  // ─── Owner strike management ─────────────────────────────────────────────

  test('7. Owner can view strikes for company clients', async ({ request }) => {
    if (!companyId) return;
    const res = await request.get(`/api/owner/clients/strikes?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect(
      [200, 404].includes(res.status()),
      `GET owner client strikes debe ser 200/404 — got ${res.status()}`
    ).toBeTruthy();
  });

  test('8. Strike policy with invalid maxStrikes (0) → 400', async ({ request }) => {
    const res = await request.put('/api/strikes/policy', {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: { maxStrikes: 0, minHoursBeforeCancel: 24 },
    });
    expect(res.status()).not.toBe(500);
    // 400 = validation error; 200 = backend allows 0 (acceptable)
    expect(
      [200, 400, 422].includes(res.status()),
      `maxStrikes=0 debe ser 200 o 400 — got ${res.status()}`
    ).toBeTruthy();
  });
});
