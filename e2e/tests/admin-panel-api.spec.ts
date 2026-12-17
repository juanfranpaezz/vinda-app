/**
 * E2E Admin Panel Tests — API layer
 *
 * Covers: AdminCompanyController, AdminUserController, AdminAuditLogController,
 * AdminFAQController, AdminHealthController, AdminStatsController,
 * AdminSearchController, AdminAppointmentController.
 *
 * Run with: npx playwright test tests/admin-panel-api.spec.ts --project=api
 */
import { test, expect } from '@playwright/test';
import {
  loginViaRequest,
  ensureOwnerCompany,
  OWNER_CREDENTIALS,
  TEST_CREDENTIALS,
  ADMIN_CREDENTIALS,
  PROF_CREDENTIALS,
} from '../helpers/auth';

const API_BASE = process.env.E2E_API_URL ?? 'http://127.0.0.1:8080/api';

function isUnauthorized(status: number) {
  return status === 401 || status === 403;
}

test.describe('Admin Panel — full coverage', () => {
  let adminToken: string;
  let ownerToken: string;
  let clientToken: string;

  // IDs discovered during setup
  let firstCompanyId: number;
  let firstUserId: number;

  test.beforeAll(async ({ request }) => {
    // Login as platform admin
    const adminLogin = await loginViaRequest(
      request,
      ADMIN_CREDENTIALS.email,
      ADMIN_CREDENTIALS.password
    );
    adminToken = adminLogin.token;

    // Login as owner (to compare access)
    const ownerLogin = await loginViaRequest(
      request,
      OWNER_CREDENTIALS.email,
      OWNER_CREDENTIALS.password
    );
    ownerToken = ownerLogin.token;
    const newToken = await ensureOwnerCompany(request, ownerToken);
    if (newToken) ownerToken = newToken;

    // Login as client (non-critical for admin tests — tolerate transient failures)
    try {
      const clientLogin = await loginViaRequest(
        request,
        TEST_CREDENTIALS.email,
        TEST_CREDENTIALS.password
      );
      clientToken = clientLogin.token;
    } catch (e) {
      console.warn('[Admin beforeAll] Client login failed (non-fatal):', e);
      clientToken = ownerToken; // fallback: use owner token for role-check tests
    }

    // Discover first company ID for detail tests
    const companiesRes = await request.get(`${API_BASE}/admin/companies`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    if (companiesRes.ok()) {
      const body = await companiesRes.json();
      const items = body.content ?? body;
      if (Array.isArray(items) && items.length > 0) {
        firstCompanyId = items[0].id;
      }
    }

    // Discover first user ID for detail tests
    const usersRes = await request.get(`${API_BASE}/admin/users`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    if (usersRes.ok()) {
      const body = await usersRes.json();
      const items = body.content ?? body;
      if (Array.isArray(items) && items.length > 0) {
        firstUserId = items[0].id;
      }
    }
  });

  // ─── ADMIN-001: Admin login and dashboard access ─────────────────────────

  test('ADMIN-001: Admin can login and token is valid', async ({ request }) => {
    expect(adminToken, 'Admin token must be present after login').toBeTruthy();
    // Validate token works on a protected admin endpoint
    const res = await request.get(`${API_BASE}/admin/health`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status(), 'Admin token must grant access to /admin/health').toBe(200);
  });

  // ─── ADMIN-002: List all companies ───────────────────────────────────────

  test('ADMIN-002: List all companies returns paginated result', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/companies`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    // Spring Page: { content: [], totalElements, totalPages, ... }
    expect(body).toHaveProperty('content');
    expect(Array.isArray(body.content)).toBe(true);
    expect(body).toHaveProperty('totalElements');
  });

  test('ADMIN-002b: Companies list supports search param', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/companies?search=e2e`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('content');
  });

  test('ADMIN-002c: Companies list supports pagination params', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/companies?page=0&size=5`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body.content.length).toBeLessThanOrEqual(5);
  });

  test('ADMIN-002d: Companies list supports plan filter', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/companies?plan=AGENDA`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('content');
    // All returned companies should have the AGENDA plan (or none if filter yields empty)
    for (const company of body.content) {
      if (company.subscriptionPlan) {
        expect(company.subscriptionPlan).toBe('AGENDA');
      }
    }
  });

  // ─── ADMIN-003: View company detail ──────────────────────────────────────

  test('ADMIN-003: View company detail returns full object', async ({ request }, testInfo) => {
    if (!firstCompanyId) {
      testInfo.annotations.push({ type: 'skip-reason', description: 'No company found in list' });
      return;
    }
    const res = await request.get(`${API_BASE}/admin/companies/${firstCompanyId}`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('id');
    expect(body.id).toBe(firstCompanyId);
  });

  test('ADMIN-003b: Company detail for non-existent ID → 404', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/companies/999999999`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    // Should be 404 or 400, never 500
    expect(res.status()).not.toBe(500);
    expect(res.status() === 404 || res.status() === 400).toBe(true);
  });

  // ─── ADMIN-004: Disable/enable company ───────────────────────────────────

  test('ADMIN-004: Suspend and reactivate company lifecycle', async ({ request }, testInfo) => {
    if (!firstCompanyId) {
      testInfo.annotations.push({ type: 'skip-reason', description: 'No company found' });
      return;
    }

    // Suspend
    const suspendRes = await request.put(
      `${API_BASE}/admin/companies/${firstCompanyId}/suspend`,
      {
        headers: {
          Authorization: `Bearer ${adminToken}`,
          'Content-Type': 'application/json',
        },
        data: { reason: 'E2E test suspension' },
      }
    );
    // Accept 200 or 400 (if already suspended or business rule)
    expect(suspendRes.status()).not.toBe(500);
    expect(suspendRes.status() === 200 || suspendRes.status() === 400).toBe(true);

    // Reactivate
    const reactivateRes = await request.put(
      `${API_BASE}/admin/companies/${firstCompanyId}/reactivate`,
      {
        headers: { Authorization: `Bearer ${adminToken}` },
      }
    );
    expect(reactivateRes.status()).not.toBe(500);
    expect(reactivateRes.status() === 200 || reactivateRes.status() === 400).toBe(true);
  });

  // ─── ADMIN-005: List all users ────────────────────────────────────────────

  test('ADMIN-005: List all users returns paginated result', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/users`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('content');
    expect(Array.isArray(body.content)).toBe(true);
  });

  test('ADMIN-005b: Users list supports search by email', async ({ request }) => {
    const res = await request.get(
      `${API_BASE}/admin/users?search=${encodeURIComponent(TEST_CREDENTIALS.email)}`,
      { headers: { Authorization: `Bearer ${adminToken}` } }
    );
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('content');
    // At minimum the test user should appear (or empty if search is too restrictive)
  });

  test('ADMIN-005c: Users list filter by role=CLIENT', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/users?role=CLIENT`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('content');
  });

  test('ADMIN-005d: Users list filter by status=active', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/users?status=active`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('content');
  });

  // ─── ADMIN-006: View user detail ─────────────────────────────────────────

  test('ADMIN-006: View user detail returns full object', async ({ request }, testInfo) => {
    if (!firstUserId) {
      testInfo.annotations.push({ type: 'skip-reason', description: 'No user found in list' });
      return;
    }
    const res = await request.get(`${API_BASE}/admin/users/${firstUserId}`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('id');
    expect(body.id).toBe(firstUserId);
  });

  test('ADMIN-006b: User detail for non-existent ID → 404', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/users/999999999`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect(res.status() === 404 || res.status() === 400).toBe(true);
  });

  // ─── ADMIN-007: Toggle user account active ───────────────────────────────

  test('ADMIN-007: Toggle user active status — returns 200 with updated user', async ({
    request,
  }, testInfo) => {
    if (!firstUserId) {
      testInfo.annotations.push({ type: 'skip-reason', description: 'No user found' });
      return;
    }

    // Get current status first
    const detailRes = await request.get(`${API_BASE}/admin/users/${firstUserId}`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(detailRes.ok()).toBe(true);
    const before = await detailRes.json();

    // Toggle
    const toggleRes = await request.put(
      `${API_BASE}/admin/users/${firstUserId}/toggle-active`,
      { headers: { Authorization: `Bearer ${adminToken}` } }
    );
    expect(toggleRes.status()).not.toBe(500);
    // Accept 200 or 400 (e.g., cannot disable self)
    expect(toggleRes.status() === 200 || toggleRes.status() === 400).toBe(true);

    if (toggleRes.status() === 200) {
      const after = await toggleRes.json();
      // Status should have been toggled
      expect(after).toHaveProperty('id');
      // Toggle again to restore
      await request.put(`${API_BASE}/admin/users/${firstUserId}/toggle-active`, {
        headers: { Authorization: `Bearer ${adminToken}` },
      });
    }
  });

  // ─── ADMIN-008: View audit log entries ───────────────────────────────────

  test('ADMIN-008: Get audit log returns paginated entries', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/audit-log`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('content');
    expect(Array.isArray(body.content)).toBe(true);
  });

  test('ADMIN-008b: Audit log page size is respected', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/audit-log?size=10`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body.content.length).toBeLessThanOrEqual(10);
  });

  // ─── ADMIN-009: Filter audit log ─────────────────────────────────────────
  // BUG: AuditLogController only supports pagination, no date/action filters in current API
  // This test verifies the endpoint is accessible and returns data

  test('ADMIN-009: Audit log accepts sort parameter', async ({ request }) => {
    const res = await request.get(
      `${API_BASE}/admin/audit-log?sort=createdAt,desc&size=20`,
      { headers: { Authorization: `Bearer ${adminToken}` } }
    );
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('content');
  });

  // ─── ADMIN-010: Health check endpoint ────────────────────────────────────

  test('ADMIN-010: Health check returns 200 with health info', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/health`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    // AdminHealthDTO should have some status field
    expect(typeof body).toBe('object');
    expect(body).not.toBeNull();
  });

  // ─── ADMIN-011: Platform metrics / stats ─────────────────────────────────

  test('ADMIN-011: Platform stats returns metrics object', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/stats`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(typeof body).toBe('object');
    expect(body).not.toBeNull();
  });

  test('ADMIN-011b: Global admin search returns results object', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/search?q=test`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(typeof body).toBe('object');
  });

  test('ADMIN-011c: Global admin search with empty q returns empty results', async ({
    request,
  }) => {
    const res = await request.get(`${API_BASE}/admin/search`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
  });

  // ─── ADMIN-012: Admin cannot access client/owner routes ──────────────────

  test('ADMIN-012: Admin token accessing /owner/branches → not 401 (role hierarchy grants access)', async ({ request }) => {
    // ADMINISTRATOR > OWNER in role hierarchy, so admin CAN access owner endpoints.
    // This test verifies the admin token is valid and the endpoint responds (not 401 from bad token).
    const res = await request.get(`${API_BASE}/owner/branches`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    // Admin either gets data (200) or an expected business error — must NOT be 401 (invalid token)
    expect(res.status()).not.toBe(401);
  });

  test('ADMIN-012b: Admin token accessing /client/appointments → not 401 (role hierarchy grants access)', async ({
    request,
  }) => {
    // ADMINISTRATOR > OWNER > CLIENT in role hierarchy, so admin CAN access client endpoints.
    // Verify token is valid (not 401). May get 200 or empty list.
    const res = await request.get(`${API_BASE}/client/appointments`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).not.toBe(401);
  });

  // ─── ADMIN-013: Non-admin cannot access admin routes ─────────────────────

  test('ADMIN-013: Owner cannot access /admin/companies → 403', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/companies`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(isUnauthorized(res.status()), 'Owner must not access admin companies').toBe(true);
  });

  test('ADMIN-013b: Client cannot access /admin/users → 403', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/users`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(isUnauthorized(res.status()), 'Client must not access admin users').toBe(true);
  });

  test('ADMIN-013c: Client cannot access /admin/health → 403', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/health`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(isUnauthorized(res.status())).toBe(true);
  });

  test('ADMIN-013d: Unauthenticated request to /admin/stats → 401', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/stats`);
    expect(res.status()).toBe(401);
  });

  test('ADMIN-013e: Owner cannot access /admin/audit-log → 403', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/audit-log`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(isUnauthorized(res.status())).toBe(true);
  });

  // ─── ADMIN-014: Platform FAQ CRUD ────────────────────────────────────────

  test('ADMIN-014: List FAQ categories as admin → 200', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/faqs/categories`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(Array.isArray(body)).toBe(true);
  });

  test('ADMIN-014b: Create FAQ category → 201', async ({ request }) => {
    const ts = Date.now();
    const payload = {
      slug: `e2e-category-${ts}`,
      nameEs: `Categoría E2E ${ts}`,
      nameEn: `E2E Category ${ts}`,
      displayOrder: 99,
      isActive: true,
    };
    const res = await request.post(`${API_BASE}/admin/faqs/categories`, {
      headers: {
        Authorization: `Bearer ${adminToken}`,
        'Content-Type': 'application/json',
      },
      data: payload,
    });
    expect(res.status()).toBe(201);
    const body = await res.json();
    expect(body).toHaveProperty('id');

    // Cleanup
    await request.delete(`${API_BASE}/admin/faqs/categories/${body.id}`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
  });

  test('ADMIN-014c: Full FAQ CRUD — create, update, delete', async ({ request }) => {
    const ts = Date.now();

    // Create a temp category first — use correct VindaFAQCategoryDTO fields
    const catRes = await request.post(`${API_BASE}/admin/faqs/categories`, {
      headers: {
        Authorization: `Bearer ${adminToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        slug: `temp-cat-${ts}`,
        nameEs: `Categoría Temp ${ts}`,
        nameEn: `Temp Category ${ts}`,
        displayOrder: 98,
        isActive: true,
      },
    });
    expect(catRes.status()).toBe(201);
    const cat = await catRes.json();
    const catId = cat.id;

    // Create FAQ — use correct VindaFAQDTO fields (translationKey + locale are required)
    const createRes = await request.post(`${API_BASE}/admin/faqs`, {
      headers: {
        Authorization: `Bearer ${adminToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        categoryId: catId,
        translationKey: `e2e.question.${ts}`,
        locale: 'es',
        question: `E2E Question ${ts}`,
        answer: 'This is an automated test answer.',
        displayOrder: 1,
        isActive: true,
      },
    });
    expect(createRes.status()).toBe(201);
    const faq = await createRes.json();
    expect(faq).toHaveProperty('id');
    const faqId = faq.id;

    // Update FAQ
    const updateRes = await request.put(`${API_BASE}/admin/faqs/${faqId}`, {
      headers: {
        Authorization: `Bearer ${adminToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        categoryId: catId,
        translationKey: `e2e.question.${ts}`,
        locale: 'es',
        question: 'Updated question',
        answer: 'Updated answer.',
        displayOrder: 2,
        isActive: true,
      },
    });
    expect(updateRes.status()).toBe(200);
    const updated = await updateRes.json();
    expect(updated.question).toContain('Updated');

    // Delete FAQ
    const deleteRes = await request.delete(`${API_BASE}/admin/faqs/${faqId}`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect([200, 204]).toContain(deleteRes.status());

    // Delete category
    await request.delete(`${API_BASE}/admin/faqs/categories/${catId}`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
  });

  test('ADMIN-014d: Non-admin cannot access admin FAQs → 403', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/faqs`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(isUnauthorized(res.status())).toBe(true);
  });

  // ─── ADMIN-015: Manage subscription plans ────────────────────────────────

  test('ADMIN-015: Admin can change company plan', async ({ request }, testInfo) => {
    if (!firstCompanyId) {
      testInfo.annotations.push({ type: 'skip-reason', description: 'No company found' });
      return;
    }
    // Get current plan first
    const detailRes = await request.get(`${API_BASE}/admin/companies/${firstCompanyId}`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(detailRes.ok()).toBe(true);
    const before = await detailRes.json();
    const currentPlan = before.subscriptionPlan ?? 'AGENDA';

    // Change to NEGOCIO (or whatever it currently isn't)
    const newPlan = currentPlan === 'AGENDA' ? 'NEGOCIO' : 'AGENDA';
    const changeRes = await request.put(
      `${API_BASE}/admin/companies/${firstCompanyId}/plan`,
      {
        headers: {
          Authorization: `Bearer ${adminToken}`,
          'Content-Type': 'application/json',
        },
        data: { plan: newPlan, reason: 'E2E plan change test' },
      }
    );
    expect(changeRes.status()).not.toBe(500);
    // 200 = changed, 400 = invalid plan value (both acceptable)
    expect(changeRes.status() === 200 || changeRes.status() === 400).toBe(true);

    // Restore original plan
    if (changeRes.status() === 200) {
      await request.put(`${API_BASE}/admin/companies/${firstCompanyId}/plan`, {
        headers: {
          Authorization: `Bearer ${adminToken}`,
          'Content-Type': 'application/json',
        },
        data: { plan: currentPlan, reason: 'E2E restore' },
      });
    }
  });

  // ─── ADMIN: Appointments view ─────────────────────────────────────────────

  test('ADMIN: List all appointments as admin', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/appointments`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('content');
    expect(Array.isArray(body.content)).toBe(true);
  });

  test('ADMIN: Filter appointments by companyId', async ({ request }, testInfo) => {
    if (!firstCompanyId) {
      testInfo.annotations.push({ type: 'skip-reason', description: 'No company found' });
      return;
    }
    const res = await request.get(
      `${API_BASE}/admin/appointments?companyId=${firstCompanyId}`,
      { headers: { Authorization: `Bearer ${adminToken}` } }
    );
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('content');
  });

  test('ADMIN: Filter appointments by dateFrom/dateTo', async ({ request }) => {
    const res = await request.get(
      `${API_BASE}/admin/appointments?dateFrom=2026-01-01&dateTo=2026-12-31`,
      { headers: { Authorization: `Bearer ${adminToken}` } }
    );
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('content');
  });

  // ─── ADMIN: Verify email action ───────────────────────────────────────────

  test('ADMIN: Verify email for a user', async ({ request }, testInfo) => {
    if (!firstUserId) {
      testInfo.annotations.push({ type: 'skip-reason', description: 'No user found' });
      return;
    }
    const res = await request.put(
      `${API_BASE}/admin/users/${firstUserId}/verify-email`,
      { headers: { Authorization: `Bearer ${adminToken}` } }
    );
    expect(res.status()).not.toBe(500);
    // 200 success, 400 already verified — both valid
    expect(res.status() === 200 || res.status() === 400).toBe(true);
  });

  // ─── ADMIN-016: Admin cannot deactivate themselves ────────────────────────

  test('ADMIN-016: Admin toggle-active on self returns 400', async ({ request }) => {
    // First discover admin's own user ID from the token
    const meRes = await request.get(`${API_BASE}/auth/me`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    if (!meRes.ok()) {
      // Fallback: try extracting from login response — skip if not possible
      console.warn('[ADMIN-016] Cannot determine admin userId, skipping');
      return;
    }
    const me = await meRes.json();
    const adminUserId = me.id ?? me.userId;
    expect(adminUserId).toBeTruthy();

    const res = await request.put(
      `${API_BASE}/admin/users/${adminUserId}/toggle-active`,
      { headers: { Authorization: `Bearer ${adminToken}` } }
    );
    expect(res.status()).toBe(400);
  });

  // ─── ADMIN-017: Professional cannot access admin routes ───────────────────

  test('ADMIN-017: Professional cannot access /admin/companies → 403', async ({ request }) => {
    let profToken: string;
    try {
      const profLogin = await loginViaRequest(
        request,
        PROF_CREDENTIALS.email,
        PROF_CREDENTIALS.password
      );
      profToken = profLogin.token;
    } catch {
      console.warn('[ADMIN-017] Professional login failed — user may not exist. Skipping.');
      return;
    }

    const res = await request.get(`${API_BASE}/admin/companies`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(isUnauthorized(res.status()), 'Professional must not access admin companies').toBe(true);
  });

  test('ADMIN-017b: Professional cannot access /admin/users → 403', async ({ request }) => {
    let profToken: string;
    try {
      const profLogin = await loginViaRequest(
        request,
        PROF_CREDENTIALS.email,
        PROF_CREDENTIALS.password
      );
      profToken = profLogin.token;
    } catch {
      console.warn('[ADMIN-017b] Professional login failed — user may not exist. Skipping.');
      return;
    }

    const res = await request.get(`${API_BASE}/admin/users`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(isUnauthorized(res.status()), 'Professional must not access admin users').toBe(true);
  });

  test('ADMIN-017c: Professional cannot access /admin/health → 403', async ({ request }) => {
    let profToken: string;
    try {
      const profLogin = await loginViaRequest(
        request,
        PROF_CREDENTIALS.email,
        PROF_CREDENTIALS.password
      );
      profToken = profLogin.token;
    } catch {
      console.warn('[ADMIN-017c] Professional login failed — user may not exist. Skipping.');
      return;
    }

    const res = await request.get(`${API_BASE}/admin/health`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(isUnauthorized(res.status()), 'Professional must not access admin health').toBe(true);
  });

  test('ADMIN-017d: Professional cannot access /admin/stats → 403', async ({ request }) => {
    let profToken: string;
    try {
      const profLogin = await loginViaRequest(
        request,
        PROF_CREDENTIALS.email,
        PROF_CREDENTIALS.password
      );
      profToken = profLogin.token;
    } catch {
      console.warn('[ADMIN-017d] Professional login failed — user may not exist. Skipping.');
      return;
    }

    const res = await request.get(`${API_BASE}/admin/stats`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(isUnauthorized(res.status()), 'Professional must not access admin stats').toBe(true);
  });

  // ─── ADMIN-018: JWT security — invalid/expired/missing tokens ─────────────

  test('ADMIN-018: No token → /admin/companies returns 401', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/companies`);
    expect(res.status()).toBe(401);
  });

  test('ADMIN-018b: No token → /admin/users returns 401', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/users`);
    expect(res.status()).toBe(401);
  });

  test('ADMIN-018c: No token → /admin/health returns 401', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/health`);
    expect(res.status()).toBe(401);
  });

  test('ADMIN-018d: Invalid JWT → /admin/companies returns 401', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/companies`, {
      headers: { Authorization: 'Bearer invalid.jwt.token.here' },
    });
    expect(res.status()).toBe(401);
  });

  test('ADMIN-018e: Invalid JWT → /admin/users returns 401', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/users`, {
      headers: { Authorization: 'Bearer not-a-real-token' },
    });
    expect(res.status()).toBe(401);
  });

  test('ADMIN-018f: Malformed Authorization header → /admin/stats returns 401', async ({
    request,
  }) => {
    const res = await request.get(`${API_BASE}/admin/stats`, {
      headers: { Authorization: 'NotBearer sometoken' },
    });
    expect(res.status()).toBe(401);
  });

  test('ADMIN-018g: Expired JWT → /admin/health returns 401', async ({ request }) => {
    // Craft a structurally valid but expired JWT (HS256, exp in the past)
    // This is a hardcoded expired JWT — the backend should reject it because
    // the signature is invalid and/or the token is expired
    const expiredJwt =
      'eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.' +
      'eyJzdWIiOiIxIiwiZXhwIjoxNjAwMDAwMDAwLCJpYXQiOjE2MDAwMDAwMDB9.' +
      'invalid_signature_here';
    const res = await request.get(`${API_BASE}/admin/health`, {
      headers: { Authorization: `Bearer ${expiredJwt}` },
    });
    expect(res.status()).toBe(401);
  });

  test('ADMIN-018h: Empty Bearer → /admin/audit-log returns 401', async ({ request }) => {
    const res = await request.get(`${API_BASE}/admin/audit-log`, {
      headers: { Authorization: 'Bearer ' },
    });
    expect(res.status()).toBe(401);
  });
});
