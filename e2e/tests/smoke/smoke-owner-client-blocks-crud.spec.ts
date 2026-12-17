import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Owner: Client Blocks Write Operations
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 * - POST   /api/owner/companies/{companyId}/client-blocks
 * - DELETE /api/owner/companies/{companyId}/client-blocks/{blockId}
 * - (GET already covered in smoke-walk-in.spec.ts)
 * - Auth guards (401/403)
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Owner — Client Blocks CRUD', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;
  let firstClientId: number | undefined;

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
        const clientsRes = await request.get(`/api/owner/clients?companyId=${companyId}&size=1`, {
          headers: { Authorization: `Bearer ${ownerToken}` },
        });
        if (clientsRes.ok()) {
          const data = await clientsRes.json();
          const list = Array.isArray(data) ? data : (data.content ?? []);
          if (list.length > 0) firstClientId = list[0].id;
        }
      }
    }
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('CLB-001: Client cannot create client blocks → 403', async ({ request }) => {
    if (!clientToken || !companyId) return;
    const res = await request.post(`/api/owner/companies/${companyId}/client-blocks`, {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: { clientId: 1, reason: 'hack' },
    });
    expect([401, 403]).toContain(res.status());
  });

  test('CLB-002: No auth on client-blocks POST → 401', async ({ request }) => {
    const res = await request.post('/api/owner/companies/1/client-blocks');
    expect(res.status()).toBe(401);
  });

  // ─── Block and unblock lifecycle ──────────────────────────────────────────

  test('CLB-010: Owner can block and unblock a client', async ({ request }) => {
    if (!ownerToken || !companyId || !firstClientId) return;

    // Create block
    const createRes = await request.post(
      `/api/owner/companies/${companyId}/client-blocks`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: {
          clientId: firstClientId,
          reason: 'Smoke test — automated block',
        },
      }
    );
    expect(createRes.status()).not.toBe(500);
    // 200/201 = blocked; 400 = already blocked; 409 = conflict
    expect([200, 201, 400, 409]).toContain(createRes.status());
    if (!createRes.ok()) return;

    const created = await createRes.json();
    const blockId: number = created.id;
    if (!blockId) return;

    // Delete block (unblock)
    const deleteRes = await request.delete(
      `/api/owner/companies/${companyId}/client-blocks/${blockId}`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect([200, 204]).toContain(deleteRes.status());
  });

  test('CLB-011: DELETE non-existent block → 404', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.delete(
      `/api/owner/companies/${companyId}/client-blocks/999999999`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    expect([400, 404]).toContain(res.status());
  });

  // ─── Tenant isolation ─────────────────────────────────────────────────────

  test('CLB-020: Cannot access client-blocks for another company → 403', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.get('/api/owner/companies/999999999/client-blocks', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    // 403 = forbidden (not owner of that company); 404 = company not found
    expect([403, 404]).toContain(res.status());
  });
});
