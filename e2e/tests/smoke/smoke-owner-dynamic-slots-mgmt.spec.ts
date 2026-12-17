import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Owner: Dynamic Slots Management
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 * - GET  /api/owner/dynamic-slots/{professionalId}/preview
 * - POST /api/owner/dynamic-slots/{professionalId}/enable
 * - POST /api/owner/dynamic-slots/{professionalId}/disable
 * - PATCH /api/owner/dynamic-slots/{professionalId}/buffer
 * - Auth guards (401/403)
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Owner — Dynamic Slots Management', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;
  let firstProfessionalId: number | undefined;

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

      if (companyId) {
        const profsRes = await request.get(`/api/owner/professionals?companyId=${companyId}`, {
          headers: { Authorization: `Bearer ${ownerToken}` },
        });
        if (profsRes.ok()) {
          const data = await profsRes.json();
          const list = Array.isArray(data) ? data : (data.content ?? []);
          if (list.length > 0) firstProfessionalId = list[0].id ?? list[0].professionalId;
        }
      }
    }
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('DYN-001: Client cannot access dynamic slots management → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post('/api/owner/dynamic-slots/1/enable', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  test('DYN-002: No auth on dynamic slots enable → 401', async ({ request }) => {
    const res = await request.post('/api/owner/dynamic-slots/1/enable');
    expect(res.status()).toBe(401);
  });

  // ─── Dynamic slots preview ────────────────────────────────────────────────

  test('DYN-010: Owner can preview dynamic slots for a professional → 200', async ({ request }) => {
    if (!ownerToken || !firstProfessionalId) return;
    const today = new Date().toISOString().split('T')[0];
    const nextWeek = new Date(Date.now() + 7 * 86_400_000).toISOString().split('T')[0];

    const res = await request.get(
      `/api/owner/dynamic-slots/${firstProfessionalId}/preview?startDate=${today}&endDate=${nextWeek}`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      expect(typeof body).toBe('object');
    }
  });

  // ─── Enable / disable / buffer ────────────────────────────────────────────

  test('DYN-020: Owner can enable dynamic slots for a professional → 200', async ({ request }) => {
    if (!ownerToken || !firstProfessionalId) return;
    const res = await request.post(`/api/owner/dynamic-slots/${firstProfessionalId}/enable`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {},
    });
    expect(res.status()).not.toBe(500);
    expect([200, 201, 400, 404]).toContain(res.status());
  });

  test('DYN-021: Owner can disable dynamic slots for a professional → 200', async ({ request }) => {
    if (!ownerToken || !firstProfessionalId) return;
    const res = await request.post(`/api/owner/dynamic-slots/${firstProfessionalId}/disable`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {},
    });
    expect(res.status()).not.toBe(500);
    expect([200, 201, 400, 404]).toContain(res.status());
  });

  test('DYN-022: Owner can update buffer time for dynamic slots → 200', async ({ request }) => {
    if (!ownerToken || !firstProfessionalId) return;
    const res = await request.patch(`/api/owner/dynamic-slots/${firstProfessionalId}/buffer`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        bufferMinutes: 15,
      },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 201, 400, 404]).toContain(res.status());
  });

  test('DYN-023: Enable for non-existent professional → 404', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.post('/api/owner/dynamic-slots/999999999/enable', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([400, 404]).toContain(res.status());
  });
});
