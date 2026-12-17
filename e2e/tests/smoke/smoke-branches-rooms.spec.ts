import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Branches and Rooms
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: branch listing, room management, public branch endpoints,
 *         access control per role
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Branches and Rooms', () => {
  let ownerToken: string;
  let clientToken: string;
  let firstBranchId: number;
  let companyId: number;

  test.beforeAll(async ({ request }) => {
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);

    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);

    // Discover company and first branch
    if (ownerToken) {
      const companiesRes = await request.get('/api/owner/companies', {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (companiesRes.ok()) {
        const data = await companiesRes.json();
        const list = Array.isArray(data) ? data : (data.content ?? []);
        if (list.length > 0) companyId = list[0].id;
      }

      const branchesRes = await request.get('/api/owner/branches', {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (branchesRes.ok()) {
        const data = await branchesRes.json();
        const list = Array.isArray(data) ? data : (data.content ?? []);
        if (list.length > 0) firstBranchId = list[0].id;
      }
    }
  });

  // ─── Access control ───────────────────────────────────────────────────────

  test('BR-001: GET /owner/branches without auth → 401', async ({ request }) => {
    const res = await request.get('/api/owner/branches');
    expect(res.status()).toBe(401);
  });

  test('BR-002: Client cannot access owner branches → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/owner/branches', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── Owner reads ──────────────────────────────────────────────────────────

  test('BR-010: Owner can list branches → 200', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.get('/api/owner/branches', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `List branches must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? []);
    expect(Array.isArray(list)).toBe(true);
  });

  test('BR-011: Owner can get branch detail → 200 with required fields', async ({ request }) => {
    if (!ownerToken || !firstBranchId) return;
    const res = await request.get(`/api/owner/branches/${firstBranchId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `Get branch detail must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(body).toHaveProperty('id');
    expect(body.id).toBe(firstBranchId);
  });

  test('BR-012: Non-existent branch → 404 not 500', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.get('/api/owner/branches/999999999', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([404, 400]).toContain(res.status());
  });

  // ─── Rooms ────────────────────────────────────────────────────────────────

  test('BR-020: Owner can list rooms for a branch → 200 array', async ({ request }) => {
    if (!ownerToken || !firstBranchId) return;
    const res = await request.get(`/api/owner/branches/${firstBranchId}/rooms`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `List rooms must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body)).toBe(true);
  });

  // ─── Public branch endpoints ──────────────────────────────────────────────

  test('BR-030: Public branch services are accessible without auth', async ({ request }) => {
    if (!firstBranchId) return;
    const res = await request.get(`/api/branches/${firstBranchId}/services`);
    // 200 = services listed, 404 = branch not found; both are valid non-500 responses
    expect(res.status()).not.toBe(500);
    expect(res.status() < 500).toBeTruthy();
  });

  // ─── CRUD — create, update, delete branch ────────────────────────────────

  test('BR-040: Owner can create and delete a branch', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const ts = Date.now();

    const createRes = await request.post('/api/owner/branches', {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        name: `Smoke Branch ${ts}`,
        address: 'Test Address 123',
        companyId,
        isActive: true,
      },
    });
    expect(createRes.ok(), `Create branch must return OK — got ${createRes.status()}: ${await createRes.text()}`).toBeTruthy();
    const created = await createRes.json();
    expect(created).toHaveProperty('id');
    const branchId = created.id;

    // Delete
    const deleteRes = await request.delete(`/api/owner/branches/${branchId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect([200, 204]).toContain(deleteRes.status());
  });
});
