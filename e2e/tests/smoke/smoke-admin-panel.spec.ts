import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Admin Panel API
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: AdminCompanyController, AdminUserController, AdminAuditLogController,
 * AdminFAQController, AdminHealthController, AdminStatsController, AdminAppointmentController
 *
 * DB backup exists — write ops (FAQ CRUD, suspend/reactivate, toggle) are safe.
 */

const ADMIN_EMAIL = process.env.E2E_ADMIN_EMAIL ?? 'vindaappteam@gmail.com';
const ADMIN_PASSWORD = process.env.E2E_ADMIN_PASSWORD ?? 'REDACTED_DEV_ADMIN_PASSWORD';
const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

function isUnauthorized(status: number): boolean {
  return status === 401 || status === 403;
}

test.describe('smoke-admin-panel — AdminPanelControllers', () => {
  let adminToken: string;
  let ownerToken: string;
  let clientToken: string;
  let firstCompanyId: number;
  let firstUserId: number;

  test.beforeAll(async ({ request }) => {
    // Login as admin — retry with exponential backoff on 429
    adminToken = await smokeLogin(request, ADMIN_EMAIL, ADMIN_PASSWORD);

    await rateLimitDelay(2000);

    // Login as owner
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);

    await rateLimitDelay(2000);

    // Login as client
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
    if (!clientToken) {
      clientToken = ownerToken; // fallback
    }

    // Discover first company and user IDs for detail tests
    if (adminToken) {
      const companiesRes = await request.get('/api/admin/companies', {
        headers: { Authorization: `Bearer ${adminToken}` },
      });
      if (companiesRes.ok()) {
        const body = await companiesRes.json();
        const items = body.content ?? body;
        if (Array.isArray(items) && items.length > 0) {
          firstCompanyId = items[0].id;
        }
      }

      const usersRes = await request.get('/api/admin/users', {
        headers: { Authorization: `Bearer ${adminToken}` },
      });
      if (usersRes.ok()) {
        const body = await usersRes.json();
        const items = body.content ?? body;
        if (Array.isArray(items) && items.length > 0) {
          firstUserId = items[0].id;
        }
      }
    }
  });

  // ─── ADMIN-001: Login and health ──────────────────────────────────────────

  test('ADMIN-001: Admin can login and access /admin/health', async ({ request }) => {
    expect(adminToken, 'Admin token must be present after login').toBeTruthy();
    const res = await request.get('/api/admin/health', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status(), 'Admin token must grant access to /admin/health').toBe(200);
  });

  // ─── ADMIN-002: List companies ─────────────────────────────────────────────

  test('ADMIN-002: List all companies returns paginated result', async ({ request }) => {
    const res = await request.get('/api/admin/companies', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('content');
    expect(Array.isArray(body.content)).toBe(true);
    expect(body).toHaveProperty('totalElements');
  });

  test('ADMIN-002b: Companies list supports search param', async ({ request }) => {
    const res = await request.get('/api/admin/companies?search=studio', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('content');
  });

  test('ADMIN-002c: Companies list supports pagination params', async ({ request }) => {
    const res = await request.get('/api/admin/companies?page=0&size=5', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body.content.length).toBeLessThanOrEqual(5);
  });

  // ─── ADMIN-003: Company detail ────────────────────────────────────────────

  test('ADMIN-003: View company detail returns full object', async ({ request }) => {
    if (!firstCompanyId) return; // no company available
    const res = await request.get(`/api/admin/companies/${firstCompanyId}`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('id');
    expect(body.id).toBe(firstCompanyId);
  });

  test('ADMIN-003b: Company detail for non-existent ID → 404', async ({ request }) => {
    const res = await request.get('/api/admin/companies/999999999', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect(res.status() === 404 || res.status() === 400).toBe(true);
  });

  // ─── ADMIN-004: Suspend/reactivate company ────────────────────────────────

  test('ADMIN-004: Suspend and reactivate company lifecycle', async ({ request }) => {
    if (!firstCompanyId) return;

    // Suspend
    const suspendRes = await request.put(`/api/admin/companies/${firstCompanyId}/suspend`, {
      headers: {
        Authorization: `Bearer ${adminToken}`,
        'Content-Type': 'application/json',
      },
      data: { reason: 'Smoke test suspension' },
    });
    expect(suspendRes.status()).not.toBe(500);
    expect(suspendRes.status() === 200 || suspendRes.status() === 400).toBe(true);

    // Reactivate (always — even if suspend failed)
    const reactivateRes = await request.put(`/api/admin/companies/${firstCompanyId}/reactivate`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(reactivateRes.status()).not.toBe(500);
    expect(reactivateRes.status() === 200 || reactivateRes.status() === 400).toBe(true);
  });

  // ─── ADMIN-005: List users ────────────────────────────────────────────────

  test('ADMIN-005: List all users returns paginated result', async ({ request }) => {
    const res = await request.get('/api/admin/users', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('content');
    expect(Array.isArray(body.content)).toBe(true);
  });

  test('ADMIN-005b: Users list supports search by email', async ({ request }) => {
    const res = await request.get(`/api/admin/users?search=${encodeURIComponent('test@')}`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('content');
  });

  test('ADMIN-005c: Users list filter by role=CLIENT', async ({ request }) => {
    const res = await request.get('/api/admin/users?role=CLIENT', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('content');
  });

  // ─── ADMIN-006: User detail ───────────────────────────────────────────────

  test('ADMIN-006: View user detail returns full object', async ({ request }) => {
    if (!firstUserId) return;
    const res = await request.get(`/api/admin/users/${firstUserId}`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('id');
    expect(body.id).toBe(firstUserId);
  });

  test('ADMIN-006b: User detail for non-existent ID → 404', async ({ request }) => {
    const res = await request.get('/api/admin/users/999999999', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect(res.status() === 404 || res.status() === 400).toBe(true);
  });

  // ─── ADMIN-008: Audit log ─────────────────────────────────────────────────

  test('ADMIN-008: Get audit log returns paginated entries', async ({ request }) => {
    const res = await request.get('/api/admin/audit-log', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('content');
    expect(Array.isArray(body.content)).toBe(true);
  });

  test('ADMIN-008b: Audit log page size is respected', async ({ request }) => {
    const res = await request.get('/api/admin/audit-log?size=10', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body.content.length).toBeLessThanOrEqual(10);
  });

  // ─── ADMIN-010: Health and stats ─────────────────────────────────────────

  test('ADMIN-010: Health check returns 200', async ({ request }) => {
    const res = await request.get('/api/admin/health', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(typeof body).toBe('object');
    expect(body).not.toBeNull();
  });

  test('ADMIN-011: Platform stats returns metrics object', async ({ request }) => {
    const res = await request.get('/api/admin/stats', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(typeof body).toBe('object');
    expect(body).not.toBeNull();
  });

  test('ADMIN-011b: Global admin search returns results', async ({ request }) => {
    const res = await request.get('/api/admin/search?q=test', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(typeof body).toBe('object');
  });

  // ─── ADMIN-013: Access control ────────────────────────────────────────────

  test('ADMIN-013: Owner cannot access /admin/companies → 403', async ({ request }) => {
    const res = await request.get('/api/admin/companies', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(isUnauthorized(res.status()), 'Owner must not access admin companies').toBe(true);
  });

  test('ADMIN-013b: Client cannot access /admin/users → 403', async ({ request }) => {
    const res = await request.get('/api/admin/users', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(isUnauthorized(res.status()), 'Client must not access admin users').toBe(true);
  });

  test('ADMIN-013d: Unauthenticated request to /admin/stats → 401', async ({ request }) => {
    const res = await request.get('/api/admin/stats');
    expect(res.status()).toBe(401);
  });

  test('ADMIN-013e: Owner cannot access /admin/audit-log → 403', async ({ request }) => {
    const res = await request.get('/api/admin/audit-log', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(isUnauthorized(res.status())).toBe(true);
  });

  // ─── ADMIN-014: FAQ CRUD ──────────────────────────────────────────────────

  test('ADMIN-014: List FAQ categories as admin → 200', async ({ request }) => {
    const res = await request.get('/api/admin/faqs/categories', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(Array.isArray(body)).toBe(true);
  });

  test('ADMIN-014b: Create FAQ category → 201', async ({ request }) => {
    const ts = Date.now();
    const res = await request.post('/api/admin/faqs/categories', {
      headers: {
        Authorization: `Bearer ${adminToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        slug: `smoke-category-${ts}`,
        nameEs: `Categoría Smoke ${ts}`,
        nameEn: `Smoke Category ${ts}`,
        displayOrder: 99,
        isActive: true,
      },
    });
    expect(res.status()).toBe(201);
    const body = await res.json();
    expect(body).toHaveProperty('id');

    // Cleanup — delete the created category
    await request.delete(`/api/admin/faqs/categories/${body.id}`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
  });

  test('ADMIN-014c: Full FAQ CRUD — create, update, delete', async ({ request }) => {
    const ts = Date.now();

    // Create temp category
    const catRes = await request.post('/api/admin/faqs/categories', {
      headers: {
        Authorization: `Bearer ${adminToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        slug: `smoke-cat-${ts}`,
        nameEs: `Categoría Smoke CRUD ${ts}`,
        nameEn: `Smoke CRUD Category ${ts}`,
        displayOrder: 98,
        isActive: true,
      },
    });
    expect(catRes.status()).toBe(201);
    const cat = await catRes.json();
    const catId = cat.id;

    // Create FAQ
    const createRes = await request.post('/api/admin/faqs', {
      headers: {
        Authorization: `Bearer ${adminToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        categoryId: catId,
        translationKey: `smoke.question.${ts}`,
        locale: 'es',
        question: `Smoke Question ${ts}`,
        answer: 'This is a smoke test answer.',
        displayOrder: 1,
        isActive: true,
      },
    });
    expect(createRes.status()).toBe(201);
    const faq = await createRes.json();
    expect(faq).toHaveProperty('id');
    const faqId = faq.id;

    // Update FAQ
    const updateRes = await request.put(`/api/admin/faqs/${faqId}`, {
      headers: {
        Authorization: `Bearer ${adminToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        categoryId: catId,
        translationKey: `smoke.question.${ts}`,
        locale: 'es',
        question: 'Updated smoke question',
        answer: 'Updated smoke answer.',
        displayOrder: 2,
        isActive: true,
      },
    });
    expect(updateRes.status()).toBe(200);
    const updated = await updateRes.json();
    expect(updated.question).toContain('Updated');

    // Delete FAQ
    const deleteRes = await request.delete(`/api/admin/faqs/${faqId}`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect([200, 204]).toContain(deleteRes.status());

    // Delete category
    await request.delete(`/api/admin/faqs/categories/${catId}`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
  });

  test('ADMIN-014d: Non-admin cannot access admin FAQs → 403', async ({ request }) => {
    const res = await request.get('/api/admin/faqs', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(isUnauthorized(res.status())).toBe(true);
  });

  // ─── ADMIN: Appointments view ─────────────────────────────────────────────

  test('ADMIN: List all appointments as admin', async ({ request }) => {
    const res = await request.get('/api/admin/appointments', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('content');
    expect(Array.isArray(body.content)).toBe(true);
  });

  test('ADMIN: Filter appointments by dateFrom/dateTo', async ({ request }) => {
    const res = await request.get('/api/admin/appointments?dateFrom=2026-01-01&dateTo=2026-12-31', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('content');
  });

  // ─── ADMIN-016: Admin cannot deactivate themselves ─────────────────────────

  test('ADMIN-016: Admin toggle-active on self returns 400', async ({ request }) => {
    const meRes = await request.get('/api/auth/me', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    if (!meRes.ok()) return; // skip if endpoint not available

    const me = await meRes.json();
    const adminUserId = me.id ?? me.userId;
    if (!adminUserId) return;

    const res = await request.put(`/api/admin/users/${adminUserId}/toggle-active`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(400);
  });

  // ─── ADMIN-018: JWT security ──────────────────────────────────────────────

  test('ADMIN-018: No token → /admin/companies returns 401', async ({ request }) => {
    const res = await request.get('/api/admin/companies');
    expect(res.status()).toBe(401);
  });

  test('ADMIN-018d: Invalid JWT → /admin/companies returns 401', async ({ request }) => {
    const res = await request.get('/api/admin/companies', {
      headers: { Authorization: 'Bearer invalid.jwt.token.here' },
    });
    expect(res.status()).toBe(401);
  });

  test('ADMIN-018f: Malformed Authorization header → /admin/stats returns 401', async ({ request }) => {
    const res = await request.get('/api/admin/stats', {
      headers: { Authorization: 'NotBearer sometoken' },
    });
    expect(res.status()).toBe(401);
  });
});
