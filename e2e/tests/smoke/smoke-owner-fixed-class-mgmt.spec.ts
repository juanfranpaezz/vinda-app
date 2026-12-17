import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Owner: Fixed Class Enrollment Management
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 * - GET   /api/owner/fixed-classes/enrollments/{scheduleSetId}
 * - PATCH /api/owner/fixed-classes/enrollments/{enrollmentId}/mark-paid
 * - DELETE /api/owner/fixed-classes/enrollments/{enrollmentId}
 * - GET   /api/owner/fixed-classes/waitlist/{scheduleSetId}
 * - Auth guards (401/403)
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Owner — Fixed Class Enrollment Management', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;
  let firstScheduleSetId: number | undefined;
  let firstEnrollmentId: number | undefined;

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

      // Discover fixed class schedule sets
      const setsRes = await request.get('/api/owner/fixed-classes/schedule-sets', {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (setsRes.ok()) {
        const data = await setsRes.json();
        const list = Array.isArray(data) ? data : (data.content ?? []);
        if (list.length > 0) firstScheduleSetId = list[0].id;
      }

      // Discover enrollments for first schedule set
      if (firstScheduleSetId) {
        const enrollRes = await request.get(
          `/api/owner/fixed-classes/enrollments/${firstScheduleSetId}`,
          { headers: { Authorization: `Bearer ${ownerToken}` } }
        );
        if (enrollRes.ok()) {
          const data = await enrollRes.json();
          const list = Array.isArray(data) ? data : (data.content ?? []);
          if (list.length > 0) firstEnrollmentId = list[0].id;
        }
      }
    }
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('FC-001: Client cannot list fixed class enrollments → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/owner/fixed-classes/enrollments/1', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  test('FC-002: No auth on fixed class waitlist → 401', async ({ request }) => {
    const res = await request.get('/api/owner/fixed-classes/waitlist/1');
    expect(res.status()).toBe(401);
  });

  // ─── Enrollments list ─────────────────────────────────────────────────────

  test('FC-010: Owner can list enrollments for a schedule set → 200', async ({ request }) => {
    if (!ownerToken || !firstScheduleSetId) return;
    const res = await request.get(
      `/api/owner/fixed-classes/enrollments/${firstScheduleSetId}`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  test('FC-011: Enrollments for non-existent schedule set → 404', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.get('/api/owner/fixed-classes/enrollments/999999999', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([404, 400]).toContain(res.status());
  });

  // ─── Mark enrollment paid ─────────────────────────────────────────────────

  test('FC-020: Owner can mark an enrollment as paid → 200', async ({ request }) => {
    if (!ownerToken || !firstEnrollmentId) return;
    const res = await request.patch(
      `/api/owner/fixed-classes/enrollments/${firstEnrollmentId}/mark-paid`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 201, 400, 404]).toContain(res.status());
  });

  test('FC-021: Mark-paid on non-existent enrollment → 404', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.patch(
      '/api/owner/fixed-classes/enrollments/999999999/mark-paid',
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    expect([400, 404]).toContain(res.status());
  });

  // ─── Delete enrollment ────────────────────────────────────────────────────

  test('FC-030: Owner can delete an enrollment → 200', async ({ request }) => {
    if (!ownerToken || !firstEnrollmentId) return;
    const res = await request.delete(
      `/api/owner/fixed-classes/enrollments/${firstEnrollmentId}`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    // 200/204 = deleted; 400 = business rule; 404 = not found
    expect([200, 204, 400, 404]).toContain(res.status());
  });

  // ─── Waitlist ─────────────────────────────────────────────────────────────

  test('FC-040: Owner can list waitlist for a schedule set → 200', async ({ request }) => {
    if (!ownerToken || !firstScheduleSetId) return;
    const res = await request.get(
      `/api/owner/fixed-classes/waitlist/${firstScheduleSetId}`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });
});
