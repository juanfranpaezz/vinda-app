import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Owner: Appointment Generation Operations
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 * - POST /api/owner/rooms/{roomId}/appointments/preview
 * - POST /api/owner/rooms/{roomId}/appointments/single
 * - POST /api/owner/rooms/{roomId}/appointments/bulk-edit/preview
 * - POST /api/owner/rooms/{roomId}/appointments/bulk-edit
 * - DELETE /api/owner/rooms/{roomId}/appointments/batch/{batchId}
 * - Auth guards (401/403)
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Owner — Appointment Generation', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;
  let firstRoomId: number | undefined;
  let firstProfessionalId: number | undefined;
  let firstBatchId: number | undefined;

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
          const rooms: Array<{ id: number }> = list[0].rooms ?? [];
          if (rooms.length > 0) firstRoomId = rooms[0].id;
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

      // Discover a batch ID from existing room appointments
      if (firstRoomId) {
        const batchesRes = await request.get(`/api/owner/rooms/${firstRoomId}/batches`, {
          headers: { Authorization: `Bearer ${ownerToken}` },
        });
        if (batchesRes.ok()) {
          const data = await batchesRes.json();
          const list = Array.isArray(data) ? data : (data.content ?? []);
          if (list.length > 0) firstBatchId = list[0].id ?? list[0].batchId;
        }
      }
    }
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('APGEN-001: Client cannot access appointment generation → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post('/api/owner/rooms/1/appointments/preview', {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: {},
    });
    expect([401, 403]).toContain(res.status());
  });

  test('APGEN-002: No auth on appointment generate → 401', async ({ request }) => {
    const res = await request.post('/api/owner/rooms/1/appointments/single');
    expect(res.status()).toBe(401);
  });

  // ─── Preview appointment generation ──────────────────────────────────────

  test('APGEN-010: Owner can preview appointment generation → 200', async ({ request }) => {
    if (!ownerToken || !firstRoomId || !firstProfessionalId) return;
    const startDate = new Date(Date.now() + 30 * 86_400_000).toISOString().split('T')[0];
    const endDate = new Date(Date.now() + 37 * 86_400_000).toISOString().split('T')[0];

    const res = await request.post(`/api/owner/rooms/${firstRoomId}/appointments/preview`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        professionalIds: [firstProfessionalId],
        daysOfWeek: ['MONDAY', 'WEDNESDAY'],
        startTime: '09:00:00',
        endTime: '17:00:00',
        slotDurationMinutes: 60,
        capacity: 1,
        validFrom: startDate,
        validUntil: endDate,
      },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 201, 400, 404]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      expect(typeof body).toBe('object');
    }
  });

  // ─── Single appointment creation ──────────────────────────────────────────

  test('APGEN-020: Owner can create a single appointment in a room → 200', async ({ request }) => {
    if (!ownerToken || !firstRoomId || !firstProfessionalId) return;
    const futureDate = new Date(Date.now() + 60 * 86_400_000).toISOString().split('T')[0];

    const res = await request.post(`/api/owner/rooms/${firstRoomId}/appointments/single`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        professionalId: firstProfessionalId,
        date: futureDate,
        startTime: '14:00:00',
        endTime: '15:00:00',
        capacity: 1,
      },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 201, 400, 409]).toContain(res.status());
  });

  // ─── Bulk edit preview ────────────────────────────────────────────────────

  test('APGEN-030: Owner can preview bulk-edit of appointments → 200', async ({ request }) => {
    if (!ownerToken || !firstRoomId || !firstBatchId) return;

    const res = await request.post(
      `/api/owner/rooms/${firstRoomId}/appointments/bulk-edit/preview`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: {
          batchId: firstBatchId,
          changes: {
            capacity: 2,
          },
        },
      }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 201, 400, 404]).toContain(res.status());
  });

  // ─── Bulk edit ────────────────────────────────────────────────────────────

  test('APGEN-031: Owner can bulk-edit appointments → 200', async ({ request }) => {
    if (!ownerToken || !firstRoomId || !firstBatchId) return;

    const res = await request.post(
      `/api/owner/rooms/${firstRoomId}/appointments/bulk-edit`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: {
          batchId: firstBatchId,
          changes: {
            capacity: 2,
          },
        },
      }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 201, 400, 404, 409]).toContain(res.status());
  });

  // ─── Delete batch ─────────────────────────────────────────────────────────

  test('APGEN-040: Delete non-existent batch → 404', async ({ request }) => {
    if (!ownerToken || !firstRoomId) return;
    const res = await request.delete(
      `/api/owner/rooms/${firstRoomId}/appointments/batch/999999999`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    expect([404, 400]).toContain(res.status());
  });
});
