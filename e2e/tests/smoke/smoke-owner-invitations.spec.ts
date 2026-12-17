import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Owner: Professional Invitations
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 * - POST /api/owner/companies/{companyId}/invite-professional
 * - GET  /api/owner/companies/{companyId}/invitations
 * - DELETE /api/owner/companies/{companyId}/invitations/{invitationId}
 * - Auth guards (401/403)
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Owner — Professional Invitations', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;

  test.beforeAll(async ({ request }) => {
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);
    await rateLimitDelay(2000);
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);

    if (ownerToken) {
      const res = await request.get('/api/owner/companies', {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (res.ok()) {
        const data = await res.json();
        const list = Array.isArray(data) ? data : (data.content ?? []);
        if (list.length > 0) companyId = list[0].id;
      }
    }
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('INV-001: GET invitations without auth → 401', async ({ request }) => {
    const res = await request.get('/api/owner/companies/1/invitations');
    expect(res.status()).toBe(401);
  });

  test('INV-002: Client cannot GET invitations → 403', async ({ request }) => {
    if (!clientToken || !companyId) return;
    const res = await request.get(`/api/owner/companies/${companyId}/invitations`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  test('INV-003: Client cannot POST invite-professional → 403', async ({ request }) => {
    if (!clientToken || !companyId) return;
    const res = await request.post(`/api/owner/companies/${companyId}/invite-professional`, {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: { email: 'hack@test.com' },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── Owner reads ──────────────────────────────────────────────────────────

  test('INV-010: Owner can list pending invitations → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/companies/${companyId}/invitations`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `List invitations must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? []);
    expect(Array.isArray(list)).toBe(true);
  });

  // ─── Invite + cancel lifecycle ────────────────────────────────────────────

  test('INV-020: Owner can invite a professional and cancel the invitation', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const ts = Date.now();

    // Invite professional by email
    const inviteRes = await request.post(
      `/api/owner/companies/${companyId}/invite-professional`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: {
          email: `smoke.prof.${ts}@test.com`,
        },
      }
    );
    // 200/201 = invitation created; 400 = already member; 409 = already invited
    expect(inviteRes.status()).not.toBe(500);
    expect([200, 201, 400, 409]).toContain(inviteRes.status());

    if (!inviteRes.ok()) return;
    const created = await inviteRes.json();
    const invitationId: number = created.id ?? created.invitationId;
    if (!invitationId) return;

    // Cancel the invitation
    const deleteRes = await request.delete(
      `/api/owner/companies/${companyId}/invitations/${invitationId}`,
      {
        headers: { Authorization: `Bearer ${ownerToken}` },
      }
    );
    expect([200, 204]).toContain(deleteRes.status());
  });

  test('INV-021: DELETE non-existent invitation → 404', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.delete(
      `/api/owner/companies/${companyId}/invitations/999999999`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    expect([404, 400]).toContain(res.status());
  });
});
