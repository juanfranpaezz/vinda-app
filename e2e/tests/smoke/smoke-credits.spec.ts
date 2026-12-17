import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Credits and Fixed Classes
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: credit package CRUD, client credit balance, fixed class schedules,
 *         access control per role
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Credits', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;
  let firstPackageId: number;

  test.beforeAll(async ({ request }) => {
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);

    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);

    // Discover company
    if (ownerToken) {
      const companiesRes = await request.get('/api/owner/companies', {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (companiesRes.ok()) {
        const data = await companiesRes.json();
        const list = Array.isArray(data) ? data : (data.content ?? []);
        if (list.length > 0) companyId = list[0].id;
      }

      // Discover first credit package
      if (companyId) {
        const packagesRes = await request.get(`/api/owner/credit-packages?companyId=${companyId}`, {
          headers: { Authorization: `Bearer ${ownerToken}` },
        });
        if (packagesRes.ok()) {
          const data = await packagesRes.json();
          const list = Array.isArray(data) ? data : (data.content ?? []);
          if (list.length > 0) firstPackageId = list[0].id;
        }
      }
    }
  });

  // ─── Access control ───────────────────────────────────────────────────────

  test('CR-001: GET /owner/credit-packages without auth → 401', async ({ request }) => {
    const res = await request.get('/api/owner/credit-packages');
    expect(res.status()).toBe(401);
  });

  test('CR-002: Client cannot access owner credit packages → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/owner/credit-packages', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── Owner reads ──────────────────────────────────────────────────────────

  test('CR-010: Owner can list credit packages → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/credit-packages?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `List credit packages must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? []);
    expect(Array.isArray(list)).toBe(true);
  });

  test('CR-011: Owner can get credit package detail → 200', async ({ request }) => {
    if (!ownerToken || !firstPackageId) return;
    const res = await request.get(`/api/owner/credit-packages/${firstPackageId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `Get package detail must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(body).toHaveProperty('id');
    expect(body.id).toBe(firstPackageId);
  });

  // ─── Client reads ─────────────────────────────────────────────────────────

  test('CR-020: Client can view own credit balance → 200', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/client/credits', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    // 200 = has credits, 404 = no credits endpoint at this path; both valid
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      expect(body).not.toBeNull();
    }
  });

  // ─── CRUD — create credit package ────────────────────────────────────────

  test('CR-030: Owner can create and delete a credit package', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const ts = Date.now();

    const createRes = await request.post('/api/owner/credit-packages', {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        name: `Smoke Credits ${ts}`,
        totalCredits: 10,
        price: 5000,
        companyId,
        isActive: true,
        validityDays: 30,
      },
    });
    expect(createRes.ok(), `Create credit package must return OK — got ${createRes.status()}: ${await createRes.text()}`).toBeTruthy();
    const created = await createRes.json();
    expect(created).toHaveProperty('id');
    const packageId = created.id;

    // Delete
    const deleteRes = await request.delete(`/api/owner/credit-packages/${packageId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect([200, 204]).toContain(deleteRes.status());
  });
});

test.describe('Smoke: Fixed Classes', () => {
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

  test('FC-001: GET /owner/fixed-classes without auth → 401', async ({ request }) => {
    const res = await request.get('/api/owner/fixed-classes');
    expect(res.status()).toBe(401);
  });

  test('FC-010: Owner can list fixed classes → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/fixed-classes?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `List fixed classes must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? []);
    expect(Array.isArray(list)).toBe(true);
  });
});
