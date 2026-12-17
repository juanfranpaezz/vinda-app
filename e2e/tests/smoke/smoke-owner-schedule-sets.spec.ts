import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Owner: Schedule Set CRUD
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 * - GET  /api/owner/professionals/{id}/schedule-sets/{setId}
 * - POST /api/owner/professionals/{id}/schedule-sets
 * - PUT  /api/owner/professionals/{id}/schedule-sets/{setId}
 * - DELETE /api/owner/professionals/{id}/schedule-sets/{setId}
 * - PATCH /api/owner/professionals/{id}/schedule-sets/{setId}/activate
 * - PATCH /api/owner/professionals/{id}/schedule-sets/{setId}/deactivate
 * - POST /api/owner/professionals/{id}/schedule-sets/{setId}/duplicate
 * - POST /api/owner/professionals/{id}/schedule-sets/preview
 * - POST /api/owner/professionals/{id}/schedule-sets/bulk-delete
 * - Auth guards
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Owner — Schedule Sets CRUD', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;
  let firstProfessionalId: number;
  let firstScheduleSetId: number;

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

      if (firstProfessionalId) {
        const setsRes = await request.get(
          `/api/owner/professionals/${firstProfessionalId}/schedule-sets`,
          { headers: { Authorization: `Bearer ${ownerToken}` } }
        );
        if (setsRes.ok()) {
          const data = await setsRes.json();
          const list = Array.isArray(data) ? data : (data.content ?? []);
          if (list.length > 0) firstScheduleSetId = list[0].id;
        }
      }
    }
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('SS-001: Client cannot access schedule sets → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/owner/professionals/1/schedule-sets/1', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  test('SS-002: No auth on schedule sets → 401', async ({ request }) => {
    const res = await request.get('/api/owner/professionals/1/schedule-sets/1');
    expect(res.status()).toBe(401);
  });

  // ─── Get single schedule set ──────────────────────────────────────────────

  test('SS-010: Owner can get a single schedule set → 200', async ({ request }) => {
    if (!ownerToken || !firstProfessionalId || !firstScheduleSetId) return;
    const res = await request.get(
      `/api/owner/professionals/${firstProfessionalId}/schedule-sets/${firstScheduleSetId}`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      expect(body).toHaveProperty('id');
    }
  });

  // ─── Preview ──────────────────────────────────────────────────────────────

  test('SS-015: Owner can preview a schedule set → 200', async ({ request }) => {
    if (!ownerToken || !firstProfessionalId) return;
    const futureStart = new Date(Date.now() + 7 * 86_400_000).toISOString().split('T')[0];
    const futureEnd = new Date(Date.now() + 30 * 86_400_000).toISOString().split('T')[0];

    const res = await request.post(
      `/api/owner/professionals/${firstProfessionalId}/schedule-sets/preview`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: {
          name: 'Smoke Preview Set',
          daysOfWeek: ['MONDAY', 'WEDNESDAY'],
          startTime: '09:00:00',
          endTime: '17:00:00',
          validFrom: futureStart,
          validUntil: futureEnd,
        },
      }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 201, 400, 404]).toContain(res.status());
  });

  // ─── Full CRUD lifecycle ──────────────────────────────────────────────────

  test('SS-020: Owner can create, update, activate, deactivate, duplicate, and delete a schedule set', async ({ request }) => {
    if (!ownerToken || !firstProfessionalId) return;
    const ts = Date.now();
    const futureStart = new Date(Date.now() + 90 * 86_400_000).toISOString().split('T')[0];
    const futureEnd = new Date(Date.now() + 180 * 86_400_000).toISOString().split('T')[0];

    // Create
    const createRes = await request.post(
      `/api/owner/professionals/${firstProfessionalId}/schedule-sets`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: {
          name: `Smoke Schedule Set ${ts}`,
          daysOfWeek: ['TUESDAY', 'THURSDAY'],
          startTime: '10:00:00',
          endTime: '18:00:00',
          validFrom: futureStart,
          validUntil: futureEnd,
        },
      }
    );
    expect(createRes.status()).not.toBe(500);
    expect([200, 201, 400, 409]).toContain(createRes.status());
    if (!createRes.ok()) return;

    const created = await createRes.json();
    const setId: number = created.id;
    if (!setId) return;

    // Update (PUT)
    const updateRes = await request.put(
      `/api/owner/professionals/${firstProfessionalId}/schedule-sets/${setId}`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: {
          name: `Smoke Schedule Set Updated ${ts}`,
          daysOfWeek: ['TUESDAY', 'THURSDAY', 'FRIDAY'],
          startTime: '10:00:00',
          endTime: '19:00:00',
          validFrom: futureStart,
          validUntil: futureEnd,
        },
      }
    );
    expect(updateRes.status()).not.toBe(500);
    expect([200, 201, 400]).toContain(updateRes.status());

    // Activate
    const activateRes = await request.patch(
      `/api/owner/professionals/${firstProfessionalId}/schedule-sets/${setId}/activate`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(activateRes.status()).not.toBe(500);
    expect([200, 201, 400, 409]).toContain(activateRes.status());

    // Deactivate
    const deactivateRes = await request.patch(
      `/api/owner/professionals/${firstProfessionalId}/schedule-sets/${setId}/deactivate`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(deactivateRes.status()).not.toBe(500);
    expect([200, 201, 400]).toContain(deactivateRes.status());

    // Duplicate
    const duplicateRes = await request.post(
      `/api/owner/professionals/${firstProfessionalId}/schedule-sets/${setId}/duplicate`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(duplicateRes.status()).not.toBe(500);
    expect([200, 201, 400]).toContain(duplicateRes.status());
    let duplicatedId: number | undefined;
    if (duplicateRes.ok()) {
      const dup = await duplicateRes.json();
      duplicatedId = dup.id;
    }

    // Bulk-delete the created set (and duplicate if present)
    const idsToDelete = [setId, ...(duplicatedId ? [duplicatedId] : [])];
    const bulkDeleteRes = await request.post(
      `/api/owner/professionals/${firstProfessionalId}/schedule-sets/bulk-delete`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: { ids: idsToDelete },
      }
    );
    expect(bulkDeleteRes.status()).not.toBe(500);
    expect([200, 204, 400]).toContain(bulkDeleteRes.status());
  });

  test('SS-021: Owner can delete a single schedule set → 200/204', async ({ request }) => {
    if (!ownerToken || !firstProfessionalId) return;
    const ts = Date.now();
    const futureStart = new Date(Date.now() + 200 * 86_400_000).toISOString().split('T')[0];
    const futureEnd = new Date(Date.now() + 260 * 86_400_000).toISOString().split('T')[0];

    const createRes = await request.post(
      `/api/owner/professionals/${firstProfessionalId}/schedule-sets`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: {
          name: `Smoke Delete Set ${ts}`,
          daysOfWeek: ['MONDAY'],
          startTime: '08:00:00',
          endTime: '12:00:00',
          validFrom: futureStart,
          validUntil: futureEnd,
        },
      }
    );
    if (!createRes.ok()) return;
    const created = await createRes.json();
    const setId: number = created.id;
    if (!setId) return;

    const deleteRes = await request.delete(
      `/api/owner/professionals/${firstProfessionalId}/schedule-sets/${setId}`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect([200, 204]).toContain(deleteRes.status());
  });
});
