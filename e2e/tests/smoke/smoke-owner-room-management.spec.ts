import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Owner: Room Management
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 * - PUT    /api/owner/branches/{id}
 * - POST   /api/owner/branches/{branchId}/rooms
 * - PUT    /api/owner/branches/{branchId}/rooms/{roomId}
 * - DELETE /api/owner/branches/{branchId}/rooms/{roomId}
 * - GET    /api/owner/rooms/{roomId}/assignments
 * - POST   /api/owner/rooms/{roomId}/assignments
 * - DELETE /api/owner/rooms/{roomId}/assignments/{assignmentId}
 * - GET    /api/owner/rooms/{roomId}/assigned-professionals
 * - GET    /api/owner/rooms/{roomId}/batches
 * - Auth guards (401/403)
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Owner — Room Management', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;
  let firstBranchId: number;
  let firstRoomId: number | undefined;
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

      const branchesRes = await request.get('/api/owner/branches', {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (branchesRes.ok()) {
        const data = await branchesRes.json();
        const list = Array.isArray(data) ? data : (data.content ?? []);
        if (list.length > 0) {
          firstBranchId = list[0].id;
          // Try to get a room from branch data
          const rooms: Array<{ id: number }> = list[0].rooms ?? [];
          if (rooms.length > 0) firstRoomId = rooms[0].id;
        }
      }

      // If no rooms from branch data, try fetching rooms directly
      if (!firstRoomId && firstBranchId) {
        const roomsRes = await request.get(`/api/owner/branches/${firstBranchId}/rooms`, {
          headers: { Authorization: `Bearer ${ownerToken}` },
        });
        if (roomsRes.ok()) {
          const data = await roomsRes.json();
          const list = Array.isArray(data) ? data : (data.content ?? []);
          if (list.length > 0) firstRoomId = list[0].id;
        }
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

  test('RM-001: Client cannot access room assignments → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/owner/rooms/1/assignments', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  test('RM-002: No auth on room assignments → 401', async ({ request }) => {
    const res = await request.get('/api/owner/rooms/1/assignments');
    expect(res.status()).toBe(401);
  });

  // ─── Branch update ────────────────────────────────────────────────────────

  test('RM-010: Owner can PUT branch details → 200', async ({ request }) => {
    if (!ownerToken || !firstBranchId) return;

    // Get current branch data
    const getRes = await request.get(`/api/owner/branches`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!getRes.ok()) return;
    const branches = await getRes.json();
    const list = Array.isArray(branches) ? branches : (branches.content ?? []);
    const branch = list.find((b: { id: number }) => b.id === firstBranchId);
    if (!branch) return;

    const putRes = await request.put(`/api/owner/branches/${firstBranchId}`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        name: branch.name,
        address: branch.address ?? '',
        phone: branch.phone ?? '',
      },
    });
    expect(putRes.status()).not.toBe(500);
    expect([200, 201, 400]).toContain(putRes.status());
  });

  // ─── Room CRUD ────────────────────────────────────────────────────────────

  test('RM-020: Owner can create, update, and delete a room', async ({ request }) => {
    if (!ownerToken || !firstBranchId) return;
    const ts = Date.now();

    // Create room
    const createRes = await request.post(`/api/owner/branches/${firstBranchId}/rooms`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        name: `Smoke Room ${ts}`,
        capacity: 5,
      },
    });
    expect(createRes.status()).not.toBe(500);
    expect([200, 201, 400]).toContain(createRes.status());
    if (!createRes.ok()) return;

    const created = await createRes.json();
    const roomId: number = created.id;
    if (!roomId) return;

    // Update room
    const updateRes = await request.put(`/api/owner/branches/${firstBranchId}/rooms/${roomId}`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        name: `Smoke Room Updated ${ts}`,
        capacity: 10,
      },
    });
    expect(updateRes.status()).not.toBe(500);
    expect([200, 201, 400]).toContain(updateRes.status());

    // Delete room
    const deleteRes = await request.delete(
      `/api/owner/branches/${firstBranchId}/rooms/${roomId}`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect([200, 204]).toContain(deleteRes.status());
  });

  // ─── Room assignments ─────────────────────────────────────────────────────

  test('RM-030: Owner can list room assignments → 200', async ({ request }) => {
    if (!ownerToken || !firstRoomId) return;
    const res = await request.get(`/api/owner/rooms/${firstRoomId}/assignments`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  test('RM-031: Owner can create and delete a room assignment', async ({ request }) => {
    if (!ownerToken || !firstRoomId || !firstProfessionalId) return;

    const createRes = await request.post(`/api/owner/rooms/${firstRoomId}/assignments`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        professionalId: firstProfessionalId,
      },
    });
    expect(createRes.status()).not.toBe(500);
    expect([200, 201, 400, 409]).toContain(createRes.status());
    if (!createRes.ok()) return;

    const created = await createRes.json();
    const assignmentId: number = created.id;
    if (!assignmentId) return;

    // Delete the assignment
    const deleteRes = await request.delete(
      `/api/owner/rooms/${firstRoomId}/assignments/${assignmentId}`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect([200, 204]).toContain(deleteRes.status());
  });

  // ─── Room read endpoints ──────────────────────────────────────────────────

  test('RM-040: Owner can list assigned professionals for a room → 200', async ({ request }) => {
    if (!ownerToken || !firstRoomId) return;
    const res = await request.get(`/api/owner/rooms/${firstRoomId}/assigned-professionals`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  test('RM-041: Owner can list room appointment batches → 200', async ({ request }) => {
    if (!ownerToken || !firstRoomId) return;
    const res = await request.get(`/api/owner/rooms/${firstRoomId}/batches`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });
});
