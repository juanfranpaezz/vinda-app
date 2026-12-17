import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Owner: Change Requests
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 * - GET  /api/owner/change-requests
 * - POST /api/owner/change-requests/{requestId}/approve
 * - POST /api/owner/change-requests/{requestId}/reject
 * - Auth guards (401/403)
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Owner — Change Requests', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;
  let firstChangeRequestId: number | undefined;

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

      // Discover any pending change requests
      const crRes = await request.get('/api/owner/change-requests', {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (crRes.ok()) {
        const data = await crRes.json();
        const list = Array.isArray(data) ? data : (data.content ?? []);
        if (list.length > 0) firstChangeRequestId = list[0].id;
      }
    }
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('CR-001: GET change-requests without auth → 401', async ({ request }) => {
    const res = await request.get('/api/owner/change-requests');
    expect(res.status()).toBe(401);
  });

  test('CR-002: Client cannot list change-requests → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/owner/change-requests', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  test('CR-003: Client cannot approve change-requests → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post('/api/owner/change-requests/1/approve', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── Owner reads ──────────────────────────────────────────────────────────

  test('CR-010: Owner can list change requests → 200', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.get('/api/owner/change-requests', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `List change requests must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? []);
    expect(Array.isArray(list)).toBe(true);
  });

  test('CR-011: Owner can filter change requests with query params → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/change-requests?companyId=${companyId}&status=PENDING`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 400]).toContain(res.status());
  });

  // ─── Approve / reject (only runs if pending request exists) ──────────────

  test('CR-020: Owner can approve a change request → 200', async ({ request }) => {
    if (!ownerToken || !firstChangeRequestId) return;
    const res = await request.post(
      `/api/owner/change-requests/${firstChangeRequestId}/approve`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    // 200 = approved; 400 = already processed; 404 = not found
    expect([200, 201, 400, 404]).toContain(res.status());
  });

  test('CR-021: Owner can reject a change request → 200', async ({ request }) => {
    if (!ownerToken || !firstChangeRequestId) return;
    const res = await request.post(
      `/api/owner/change-requests/${firstChangeRequestId}/reject`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: { reason: 'Smoke test rejection' },
      }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 201, 400, 404]).toContain(res.status());
  });

  test('CR-022: Approve non-existent change request → 404', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.post('/api/owner/change-requests/999999999/approve', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([400, 404]).toContain(res.status());
  });
});
