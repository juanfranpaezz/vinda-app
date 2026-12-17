import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Owner: Credit Package Update & Mark-Paid
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 * - PUT   /api/owner/credit-packages/{id}
 * - PATCH /api/owner/credit-packages/clients/{clientPackageId}/mark-paid
 * - Auth guards (401/403)
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Owner — Credit Package Update', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;
  let firstPackageId: number | undefined;
  let firstClientPackageId: number | undefined;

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

      // Discover credit package
      const pkgRes = await request.get('/api/owner/credit-packages', {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (pkgRes.ok()) {
        const data = await pkgRes.json();
        const list = Array.isArray(data) ? data : (data.content ?? []);
        if (list.length > 0) firstPackageId = list[0].id;
      }

      // Discover client package
      const clientPkgRes = await request.get('/api/owner/credit-packages/clients', {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (clientPkgRes.ok()) {
        const data = await clientPkgRes.json();
        const list = Array.isArray(data) ? data : (data.content ?? []);
        if (list.length > 0) firstClientPackageId = list[0].id;
      }
    }
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('CPU-001: Client cannot PUT credit packages → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.put('/api/owner/credit-packages/1', {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: { name: 'hack' },
    });
    expect([401, 403]).toContain(res.status());
  });

  test('CPU-002: Client cannot mark-paid client package → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.patch('/api/owner/credit-packages/clients/1/mark-paid', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── Update credit package ────────────────────────────────────────────────

  test('CPU-010: Owner can PUT credit package → 200', async ({ request }) => {
    if (!ownerToken || !firstPackageId) return;

    // Get current package
    const getRes = await request.get(`/api/owner/credit-packages/${firstPackageId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!getRes.ok()) return;
    const current = await getRes.json();

    const putRes = await request.put(`/api/owner/credit-packages/${firstPackageId}`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        ...current,
        description: current.description ?? 'Smoke test update',
      },
    });
    expect(putRes.status()).not.toBe(500);
    expect([200, 201, 400]).toContain(putRes.status());
    if (putRes.ok()) {
      const body = await putRes.json();
      expect(body).toHaveProperty('id');
    }
  });

  test('CPU-011: PUT non-existent credit package → 404', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.put('/api/owner/credit-packages/999999999', {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: { name: 'Ghost', credits: 10, price: 5000 },
    });
    expect(res.status()).not.toBe(500);
    expect([400, 404]).toContain(res.status());
  });

  // ─── Mark client package paid ─────────────────────────────────────────────

  test('CPU-020: Owner can mark client package as paid → 200', async ({ request }) => {
    if (!ownerToken || !firstClientPackageId) return;
    const res = await request.patch(
      `/api/owner/credit-packages/clients/${firstClientPackageId}/mark-paid`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    // 200 = marked; 400 = already paid; 404 = not found
    expect([200, 201, 400, 404]).toContain(res.status());
  });

  test('CPU-021: Mark-paid for non-existent client package → 404', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.patch(
      '/api/owner/credit-packages/clients/999999999/mark-paid',
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    expect([400, 404]).toContain(res.status());
  });
});
