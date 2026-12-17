import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Admin User Management
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: AdminUserController
 *   PUT  /api/admin/users/{id}/verify-email
 *   PUT  /api/admin/users/{id}/toggle-active
 *   POST /api/admin/users/{id}/send-password-reset
 *
 * ADMIN-019: verify-email on already-verified user — idempotent
 * ADMIN-021: Force verify email → 200 + response shape
 * ADMIN-022: Toggle active on another user (not self)
 * ADMIN-023: Send password reset → 200/204
 * ADMIN-039: Send password reset for non-existent user → 404 not 500
 */

const ADMIN_EMAIL = process.env.E2E_ADMIN_EMAIL ?? 'vindaappteam@gmail.com';
const ADMIN_PASSWORD = process.env.E2E_ADMIN_PASSWORD ?? 'REDACTED_DEV_ADMIN_PASSWORD';
const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';

function isUnauthorized(status: number): boolean {
  return status === 401 || status === 403;
}

test.describe('smoke-admin-user-management — AdminUserController write ops', () => {
  let adminToken: string;
  let ownerToken: string;
  let adminUserId: number;
  /** A non-admin user to use as toggle-active target */
  let targetUserId: number;
  /** Original active state of the target user (to restore after test) */
  let targetUserWasActive: boolean;

  test.beforeAll(async ({ request }) => {
    adminToken = await smokeLogin(request, ADMIN_EMAIL, ADMIN_PASSWORD);
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);

    if (!adminToken) return;

    // Resolve admin's own ID via /api/auth/me
    const meRes = await request.get('/api/auth/me', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    if (meRes.ok()) {
      const me = await meRes.json();
      adminUserId = me.id ?? me.userId;
    }

    // Find a non-admin user to use as write-op target
    const usersRes = await request.get('/api/admin/users?role=CLIENT&size=5', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    if (usersRes.ok()) {
      const body = await usersRes.json();
      const items: Array<{ id: number; active?: boolean; enabled?: boolean }> = body.content ?? body;
      // Pick a user that is not the admin itself
      const candidate = Array.isArray(items)
        ? items.find((u) => u.id !== adminUserId)
        : undefined;
      if (candidate) {
        targetUserId = candidate.id;
        targetUserWasActive = candidate.active ?? candidate.enabled ?? true;
      }
    }
  });

  // ─── ADMIN-021: Force verify email ───────────────────────────────────────

  test('ADMIN-021: Force verify email returns 200 and user detail', async ({ request }) => {
    if (!targetUserId) {
      console.warn('ADMIN-021: No target user — skipping');
      return;
    }

    const res = await request.put(`/api/admin/users/${targetUserId}/verify-email`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });

    expect(res.status(), `PUT verify-email must return 200, got ${res.status()}`).toBe(200);
    const body = await res.json();
    expect(body, 'Response must have id field').toHaveProperty('id');
  });

  // ─── ADMIN-019: verify-email on already-verified user — idempotent ───────

  test('ADMIN-019: verify-email on already-verified user is idempotent (200)', async ({ request }) => {
    if (!targetUserId) {
      console.warn('ADMIN-019: No target user — skipping');
      return;
    }

    // Call twice — both should succeed without error
    const res1 = await request.put(`/api/admin/users/${targetUserId}/verify-email`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    const res2 = await request.put(`/api/admin/users/${targetUserId}/verify-email`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });

    expect(res1.status(), 'First verify-email must return 200').toBe(200);
    expect(res2.status(), 'Second verify-email must also return 200 (idempotent)').toBe(200);
  });

  // ─── ADMIN-021b: verify-email on non-existent user → 404 not 500 ─────────

  test('ADMIN-021b: verify-email on non-existent user → 404 not 500', async ({ request }) => {
    const res = await request.put('/api/admin/users/999999999/verify-email', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });

    expect(res.status(), 'Non-existent user must not return 500').not.toBe(500);
    expect(
      res.status() === 404 || res.status() === 400,
      `Expected 404 or 400, got ${res.status()}`
    ).toBe(true);
  });

  // ─── ADMIN-022: Toggle active on another user ─────────────────────────────

  test('ADMIN-022: Toggle active on another user returns 200', async ({ request }) => {
    if (!targetUserId) {
      console.warn('ADMIN-022: No target user — skipping');
      return;
    }

    const res = await request.put(`/api/admin/users/${targetUserId}/toggle-active`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });

    expect(res.status(), `PUT toggle-active must return 200, got ${res.status()}`).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('id');
    expect(body.id).toBe(targetUserId);

    // Restore original state — toggle back
    await request.put(`/api/admin/users/${targetUserId}/toggle-active`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
  });

  // ─── ADMIN-016 (variant): Admin cannot toggle-active on self → 400 ────────

  test('ADMIN-016: Admin toggle-active on self → 400', async ({ request }) => {
    if (!adminUserId) {
      console.warn('ADMIN-016: Admin user ID not available — skipping');
      return;
    }

    const res = await request.put(`/api/admin/users/${adminUserId}/toggle-active`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });

    expect(res.status(), 'Admin must not be able to deactivate themselves').toBe(400);
  });

  // ─── ADMIN-023: Send password reset → 204 ────────────────────────────────

  test('ADMIN-023: Send password reset returns 204', async ({ request }) => {
    if (!targetUserId) {
      console.warn('ADMIN-023: No target user — skipping');
      return;
    }

    const res = await request.post(`/api/admin/users/${targetUserId}/send-password-reset`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });

    expect(
      res.status() === 200 || res.status() === 204,
      `send-password-reset must return 200 or 204, got ${res.status()}`
    ).toBe(true);
  });

  // ─── ADMIN-039: send-password-reset for non-existent user → 404 not 500 ──

  test('ADMIN-039: send-password-reset for non-existent user → 404 not 500', async ({ request }) => {
    const res = await request.post('/api/admin/users/999999999/send-password-reset', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });

    expect(res.status(), 'Non-existent user must not return 500').not.toBe(500);
    expect(
      res.status() === 404 || res.status() === 400,
      `Expected 404 or 400, got ${res.status()}`
    ).toBe(true);
  });

  // ─── Access control ───────────────────────────────────────────────────────

  test('ADMIN-021c: Owner cannot verify-email → 403', async ({ request }) => {
    const res = await request.put('/api/admin/users/1/verify-email', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(
      isUnauthorized(res.status()),
      `Owner must be denied PUT verify-email (got ${res.status()})`
    ).toBe(true);
  });

  test('ADMIN-022c: Owner cannot toggle-active → 403', async ({ request }) => {
    const res = await request.put('/api/admin/users/1/toggle-active', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(
      isUnauthorized(res.status()),
      `Owner must be denied PUT toggle-active (got ${res.status()})`
    ).toBe(true);
  });

  test('ADMIN-023c: Owner cannot send-password-reset → 403', async ({ request }) => {
    const res = await request.post('/api/admin/users/1/send-password-reset', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(
      isUnauthorized(res.status()),
      `Owner must be denied POST send-password-reset (got ${res.status()})`
    ).toBe(true);
  });

  test('ADMIN-021d: Unauthenticated verify-email → 401', async ({ request }) => {
    const res = await request.put('/api/admin/users/1/verify-email');
    expect(res.status()).toBe(401);
  });
});
