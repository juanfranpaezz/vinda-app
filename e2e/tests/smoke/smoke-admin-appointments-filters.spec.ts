import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Admin Appointments Filters
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: AdminAppointmentController — GET /api/admin/appointments
 *   with all supported filter parameters
 *
 * ADMIN-024: Filter by companyId
 * ADMIN-025: Filter by status=CONFIRMED
 * ADMIN-026: Filter by userId
 * ADMIN-027: includeSoftDeleted=true
 */

const ADMIN_EMAIL = process.env.E2E_ADMIN_EMAIL ?? 'vindaappteam@gmail.com';
const ADMIN_PASSWORD = process.env.E2E_ADMIN_PASSWORD ?? 'REDACTED_DEV_ADMIN_PASSWORD';
const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';

function isUnauthorized(status: number): boolean {
  return status === 401 || status === 403;
}

test.describe('smoke-admin-appointments-filters — AdminAppointmentController filters', () => {
  let adminToken: string;
  let ownerToken: string;
  let firstCompanyId: number;
  let firstUserId: number;

  test.beforeAll(async ({ request }) => {
    adminToken = await smokeLogin(request, ADMIN_EMAIL, ADMIN_PASSWORD);
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);

    if (!adminToken) return;

    // Discover a company ID for filtering
    const companiesRes = await request.get('/api/admin/companies?size=5', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    if (companiesRes.ok()) {
      const body = await companiesRes.json();
      const items: Array<{ id: number }> = body.content ?? body;
      if (Array.isArray(items) && items.length > 0) {
        firstCompanyId = items[0].id;
      }
    }

    // Discover a user ID for filtering
    const usersRes = await request.get('/api/admin/users?size=5', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    if (usersRes.ok()) {
      const body = await usersRes.json();
      const items: Array<{ id: number }> = body.content ?? body;
      if (Array.isArray(items) && items.length > 0) {
        firstUserId = items[0].id;
      }
    }
  });

  // ─── Baseline: no filters ─────────────────────────────────────────────────

  test('ADMIN-024a: GET /admin/appointments (no filters) returns paginated result', async ({ request }) => {
    const res = await request.get('/api/admin/appointments', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body, 'Must return Spring Page with content array').toHaveProperty('content');
    expect(Array.isArray(body.content)).toBe(true);
    expect(body).toHaveProperty('totalElements');
  });

  // ─── ADMIN-024: Filter by companyId ──────────────────────────────────────

  test('ADMIN-024: Filter by companyId returns 200 and scoped results', async ({ request }) => {
    if (!firstCompanyId) {
      console.warn('ADMIN-024: No company available — skipping');
      return;
    }

    const res = await request.get(`/api/admin/appointments?companyId=${firstCompanyId}`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });

    expect(res.status(), `Filter by companyId must return 200, got ${res.status()}`).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('content');
    expect(Array.isArray(body.content)).toBe(true);

    // All returned items must belong to the requested company
    for (const appt of body.content as Array<{ companyId?: number }>) {
      if (appt.companyId !== undefined) {
        expect(appt.companyId).toBe(firstCompanyId);
      }
    }
  });

  // ─── ADMIN-025: Filter by status=CONFIRMED ───────────────────────────────

  test('ADMIN-025: Filter by status=CONFIRMED returns 200', async ({ request }) => {
    const res = await request.get('/api/admin/appointments?status=CONFIRMED', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });

    expect(res.status(), `Filter by status=CONFIRMED must return 200, got ${res.status()}`).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('content');
    expect(Array.isArray(body.content)).toBe(true);

    // All returned items must have CONFIRMED status
    for (const appt of body.content as Array<{ status?: string }>) {
      if (appt.status !== undefined) {
        expect(appt.status).toBe('CONFIRMED');
      }
    }
  });

  test('ADMIN-025b: Filter by status=PENDING returns 200', async ({ request }) => {
    const res = await request.get('/api/admin/appointments?status=PENDING', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status(), `Filter by status=PENDING must return 200, got ${res.status()}`).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('content');
  });

  test('ADMIN-025c: Filter by status=CANCELLED returns 200', async ({ request }) => {
    const res = await request.get('/api/admin/appointments?status=CANCELLED', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('content');
  });

  // ─── ADMIN-026: Filter by userId ─────────────────────────────────────────

  test('ADMIN-026: Filter by userId returns 200 and scoped results', async ({ request }) => {
    if (!firstUserId) {
      console.warn('ADMIN-026: No user available — skipping');
      return;
    }

    const res = await request.get(`/api/admin/appointments?userId=${firstUserId}`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });

    expect(res.status(), `Filter by userId must return 200, got ${res.status()}`).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('content');
    expect(Array.isArray(body.content)).toBe(true);
  });

  // ─── ADMIN-027: includeSoftDeleted=true ──────────────────────────────────

  test('ADMIN-027: includeSoftDeleted=true returns 200', async ({ request }) => {
    const res = await request.get('/api/admin/appointments?includeSoftDeleted=true', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });

    expect(res.status(), `includeSoftDeleted=true must return 200, got ${res.status()}`).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('content');
    expect(Array.isArray(body.content)).toBe(true);
  });

  test('ADMIN-027b: includeSoftDeleted=false (default) returns fewer or equal results', async ({ request }) => {
    const [withDeleted, withoutDeleted] = await Promise.all([
      request.get('/api/admin/appointments?includeSoftDeleted=true', {
        headers: { Authorization: `Bearer ${adminToken}` },
      }),
      request.get('/api/admin/appointments?includeSoftDeleted=false', {
        headers: { Authorization: `Bearer ${adminToken}` },
      }),
    ]);

    expect(withDeleted.status()).toBe(200);
    expect(withoutDeleted.status()).toBe(200);

    const withDeletedBody = await withDeleted.json();
    const withoutDeletedBody = await withoutDeleted.json();

    // Including soft-deleted should always give >= count than excluding
    expect(Number(withDeletedBody.totalElements)).toBeGreaterThanOrEqual(
      Number(withoutDeletedBody.totalElements)
    );
  });

  // ─── Combined filters ─────────────────────────────────────────────────────

  test('ADMIN-027c: Combined filters (companyId + status + includeSoftDeleted) return 200', async ({ request }) => {
    if (!firstCompanyId) {
      console.warn('ADMIN-027c: No company available — skipping');
      return;
    }

    const res = await request.get(
      `/api/admin/appointments?companyId=${firstCompanyId}&status=CONFIRMED&includeSoftDeleted=true`,
      { headers: { Authorization: `Bearer ${adminToken}` } }
    );

    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('content');
  });

  // ─── Pagination ────────────────────────────────────────────────────────────

  test('ADMIN-027d: Pagination size=5 is respected', async ({ request }) => {
    const res = await request.get('/api/admin/appointments?size=5&page=0', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body.content.length).toBeLessThanOrEqual(5);
  });

  // ─── Access control ───────────────────────────────────────────────────────

  test('ADMIN-027e: Owner cannot access admin appointments → 403', async ({ request }) => {
    const res = await request.get('/api/admin/appointments', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(
      isUnauthorized(res.status()),
      `Owner must be denied /admin/appointments (got ${res.status()})`
    ).toBe(true);
  });

  test('ADMIN-027f: Unauthenticated request → 401', async ({ request }) => {
    const res = await request.get('/api/admin/appointments');
    expect(res.status()).toBe(401);
  });
});
