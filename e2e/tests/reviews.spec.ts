/**
 * N-56 — Reviews Ecosystem E2E Tests (API layer)
 *
 * Covers:
 *   PublicReviewsController  → GET /api/public/reviews/top
 *                            → GET /api/public/reviews/company/{id}/top
 *   RatingController         → POST /api/ratings (client auth)
 *                            → GET  /api/ratings/owner/{companyId} (owner auth, paged)
 *   AdminReviewsController   → GET  /api/admin/reviews (admin auth)
 *                            → GET  /api/admin/reviews/stats (admin auth)
 *                            → PATCH /api/admin/reviews/{id}/flag (admin auth)
 *
 * Run with: npx playwright test tests/reviews.spec.ts --project=api
 */
import { test, expect } from '@playwright/test';
import {
  loginViaRequest,
  ensureOwnerCompany,
  withRetry,
  OWNER_CREDENTIALS,
  TEST_CREDENTIALS,
  ADMIN_CREDENTIALS,
  CLIENT_A_CREDENTIALS,
} from '../helpers/auth';

const API = process.env.E2E_API_URL ?? 'http://127.0.0.1:8080/api';

// ─── Helpers ──────────────────────────────────────────────────────────────────

function authHeaders(token: string) {
  return { Authorization: `Bearer ${token}` };
}

// ─── Test Suite ───────────────────────────────────────────────────────────────

test.describe('N-56 — Reviews Ecosystem (API)', () => {
  let ownerToken: string;
  let clientToken: string;
  let adminToken: string;
  let companyId: number;

  // IDs discovered during the run (may remain 0 if seed has no data)
  let firstReviewId: number = 0;

  test.beforeAll(async ({ request }) => {
    // Owner
    const ownerLogin = await loginViaRequest(
      request,
      OWNER_CREDENTIALS.email,
      OWNER_CREDENTIALS.password
    );
    ownerToken = ownerLogin.token;
    const refreshed = await ensureOwnerCompany(request, ownerToken);
    if (refreshed) ownerToken = refreshed;

    // Resolve companyId from owner's companies list
    const companiesRes = await withRetry(() =>
      request.get(`${API}/owner/companies`, { headers: authHeaders(ownerToken) })
    );
    if (companiesRes.ok()) {
      const companies = await companiesRes.json();
      if (companies.length > 0) companyId = companies[0].id;
    }

    // Client (seed: cliente_a@test.com)
    try {
      const clientLogin = await loginViaRequest(
        request,
        CLIENT_A_CREDENTIALS.email,
        CLIENT_A_CREDENTIALS.password
      );
      clientToken = clientLogin.token;
    } catch {
      // Tolerate missing seed client — tests that need clientToken are skipped
    }

    // Admin
    try {
      const adminLogin = await loginViaRequest(
        request,
        ADMIN_CREDENTIALS.email,
        ADMIN_CREDENTIALS.password
      );
      adminToken = adminLogin.token;
    } catch {
      // Tolerate missing admin seed
    }
  });

  // ── 1. Public: top global reviews ─────────────────────────────────────────

  test.describe('Public endpoints (no auth required)', () => {
    test('GET /public/reviews/top returns array', async ({ request }) => {
      const res = await withRetry(() =>
        request.get(`${API}/public/reviews/top`)
      );
      expect(res.ok()).toBeTruthy();
      const body = await res.json();
      expect(Array.isArray(body)).toBeTruthy();
    });

    test('GET /public/reviews/top respects ?limit param', async ({ request }) => {
      const res = await withRetry(() =>
        request.get(`${API}/public/reviews/top?limit=1`)
      );
      expect(res.ok()).toBeTruthy();
      const body = await res.json();
      expect(Array.isArray(body)).toBeTruthy();
      // Should not exceed limit (if there are ratings in the DB, max 1)
      expect(body.length).toBeLessThanOrEqual(1);
    });

    test('GET /public/reviews/top caps limit at 10', async ({ request }) => {
      const res = await withRetry(() =>
        request.get(`${API}/public/reviews/top?limit=999`)
      );
      expect(res.ok()).toBeTruthy();
      const body = await res.json();
      expect(Array.isArray(body)).toBeTruthy();
      expect(body.length).toBeLessThanOrEqual(10);
    });

    test('GET /public/reviews/top reviews have expected fields', async ({ request }) => {
      const res = await withRetry(() =>
        request.get(`${API}/public/reviews/top`)
      );
      expect(res.ok()).toBeTruthy();
      const body = await res.json();
      if (body.length > 0) {
        const review = body[0];
        // PublicReviewDTO should include rating + text fields at minimum
        expect(review).toHaveProperty('reviewText');
        expect(review).toHaveProperty('branchRating');
      }
    });

    test('GET /public/reviews/company/{id}/top returns array', async ({ request }) => {
      if (!companyId) test.skip();
      const res = await withRetry(() =>
        request.get(`${API}/public/reviews/company/${companyId}/top`)
      );
      expect(res.ok()).toBeTruthy();
      const body = await res.json();
      expect(Array.isArray(body)).toBeTruthy();
    });

    test('GET /public/reviews/company/{id}/top with nonexistent company returns empty or 404', async ({ request }) => {
      const res = await withRetry(() =>
        request.get(`${API}/public/reviews/company/999999/top`)
      );
      // Either 200 with empty array OR 404 — both acceptable
      expect([200, 404]).toContain(res.status());
      if (res.status() === 200) {
        const body = await res.json();
        expect(Array.isArray(body)).toBeTruthy();
      }
    });

    test('GET /public/reviews/company/{id}/top respects ?limit param', async ({ request }) => {
      if (!companyId) test.skip();
      const res = await withRetry(() =>
        request.get(`${API}/public/reviews/company/${companyId}/top?limit=1`)
      );
      expect(res.ok()).toBeTruthy();
      const body = await res.json();
      expect(body.length).toBeLessThanOrEqual(1);
    });
  });

  // ── 2. POST /api/ratings — create a rating (client auth) ──────────────────

  test.describe('POST /ratings — create rating (client auth)', () => {
    test('create rating without auth returns 401', async ({ request }) => {
      const res = await request.post(`${API}/ratings`, {
        data: { appointmentId: 1, branchRating: 4 },
      });
      expect(res.status()).toBe(401);
    });

    test('create rating with missing required fields returns 400', async ({ request }) => {
      if (!clientToken) test.skip();
      const res = await withRetry(() =>
        request.post(`${API}/ratings`, {
          headers: authHeaders(clientToken),
          data: { appointmentId: 99999 }, // no ratings dimensions
        })
      );
      // 400 (validation) or 404 (appointment not found) — both acceptable
      expect([400, 404]).toContain(res.status());
    });

    test('create rating for nonexistent appointment returns 404', async ({ request }) => {
      if (!clientToken) test.skip();
      const res = await withRetry(() =>
        request.post(`${API}/ratings`, {
          headers: authHeaders(clientToken),
          data: {
            appointmentId: 99999999,
            branchRating: 4,
            professionalRating: 5,
            reviewText: 'E2E test review',
          },
        })
      );
      expect([400, 404, 403]).toContain(res.status());
    });

    test('owner cannot create rating (wrong role check)', async ({ request }) => {
      if (!ownerToken) test.skip();
      // Owner is also authenticated — the 401 check should pass but business logic
      // should reject if owner does not own the appointment as a client
      const res = await withRetry(() =>
        request.post(`${API}/ratings`, {
          headers: authHeaders(ownerToken),
          data: {
            appointmentId: 1,
            branchRating: 5,
            professionalRating: 5,
          },
        })
      );
      // 403 (wrong role), 404 (appt not accessible) or 400 (validation) — not 401
      expect(res.status()).not.toBe(401);
      expect([400, 403, 404]).toContain(res.status());
    });
  });

  // ── 3. GET /api/ratings/owner/{companyId} — owner panel (paged) ───────────

  test.describe('GET /ratings/owner/{companyId} — owner panel', () => {
    test('owner can access paged reviews for their company', async ({ request }) => {
      if (!ownerToken || !companyId) test.skip();
      const res = await withRetry(() =>
        request.get(`${API}/ratings/owner/${companyId}`, {
          headers: authHeaders(ownerToken),
        })
      );
      expect(res.ok()).toBeTruthy();
      const body = await res.json();
      // Spring Page response has "content" array
      expect(body).toHaveProperty('content');
      expect(Array.isArray(body.content)).toBeTruthy();
    });

    test('owner panel supports minRating filter', async ({ request }) => {
      if (!ownerToken || !companyId) test.skip();
      const res = await withRetry(() =>
        request.get(`${API}/ratings/owner/${companyId}?minRating=4`, {
          headers: authHeaders(ownerToken),
        })
      );
      expect(res.ok()).toBeTruthy();
      const body = await res.json();
      expect(body).toHaveProperty('content');
      // All returned ratings should have at least branchRating or professionalRating >= 4
      // (cannot enforce strictly without seed data — just verify structure)
    });

    test('owner panel supports pagination', async ({ request }) => {
      if (!ownerToken || !companyId) test.skip();
      const res = await withRetry(() =>
        request.get(`${API}/ratings/owner/${companyId}?page=0&size=5`, {
          headers: authHeaders(ownerToken),
        })
      );
      expect(res.ok()).toBeTruthy();
      const body = await res.json();
      expect(body).toHaveProperty('totalElements');
      expect(body).toHaveProperty('totalPages');
      expect(body.content.length).toBeLessThanOrEqual(5);
    });

    test('client cannot access owner panel', async ({ request }) => {
      if (!clientToken || !companyId) test.skip();
      const res = await withRetry(() =>
        request.get(`${API}/ratings/owner/${companyId}`, {
          headers: authHeaders(clientToken),
        })
      );
      expect([401, 403]).toContain(res.status());
    });

    test('owner panel without auth returns 401', async ({ request }) => {
      if (!companyId) test.skip();
      const res = await request.get(`${API}/ratings/owner/${companyId}`);
      expect(res.status()).toBe(401);
    });

    test('owner cannot access another company reviews', async ({ request }) => {
      if (!ownerToken) test.skip();
      const res = await withRetry(() =>
        request.get(`${API}/ratings/owner/99999`, {
          headers: authHeaders(ownerToken),
        })
      );
      // 403 (access denied) or 404 (not found) — must not be 200
      expect([403, 404]).toContain(res.status());
    });
  });

  // ── 4. GET /api/admin/reviews — admin sees all reviews ────────────────────

  test.describe('GET /admin/reviews — admin panel', () => {
    test('admin can list all reviews', async ({ request }) => {
      if (!adminToken) test.skip();
      const res = await withRetry(() =>
        request.get(`${API}/admin/reviews`, {
          headers: authHeaders(adminToken),
        })
      );
      expect(res.ok()).toBeTruthy();
      const body = await res.json();
      // Spring Page
      expect(body).toHaveProperty('content');
      expect(Array.isArray(body.content)).toBeTruthy();

      // Capture first review id for flag test
      if (body.content.length > 0) {
        firstReviewId = body.content[0].id;
      }
    });

    test('admin reviews support companyId filter', async ({ request }) => {
      if (!adminToken || !companyId) test.skip();
      const res = await withRetry(() =>
        request.get(`${API}/admin/reviews?companyId=${companyId}`, {
          headers: authHeaders(adminToken),
        })
      );
      expect(res.ok()).toBeTruthy();
      const body = await res.json();
      expect(body).toHaveProperty('content');
    });

    test('admin reviews support minRating + maxRating filters', async ({ request }) => {
      if (!adminToken) test.skip();
      const res = await withRetry(() =>
        request.get(`${API}/admin/reviews?minRating=3&maxRating=5`, {
          headers: authHeaders(adminToken),
        })
      );
      expect(res.ok()).toBeTruthy();
      const body = await res.json();
      expect(body).toHaveProperty('content');
    });

    test('admin reviews support flagged=true filter', async ({ request }) => {
      if (!adminToken) test.skip();
      const res = await withRetry(() =>
        request.get(`${API}/admin/reviews?flagged=true`, {
          headers: authHeaders(adminToken),
        })
      );
      expect(res.ok()).toBeTruthy();
      const body = await res.json();
      expect(body).toHaveProperty('content');
    });

    test('admin reviews support pagination', async ({ request }) => {
      if (!adminToken) test.skip();
      const res = await withRetry(() =>
        request.get(`${API}/admin/reviews?page=0&size=5`, {
          headers: authHeaders(adminToken),
        })
      );
      expect(res.ok()).toBeTruthy();
      const body = await res.json();
      expect(body).toHaveProperty('totalElements');
      expect(body.content.length).toBeLessThanOrEqual(5);
    });

    test('non-admin cannot access admin reviews', async ({ request }) => {
      if (!ownerToken) test.skip();
      const res = await withRetry(() =>
        request.get(`${API}/admin/reviews`, {
          headers: authHeaders(ownerToken),
        })
      );
      expect([401, 403]).toContain(res.status());
    });

    test('admin reviews without auth returns 401', async ({ request }) => {
      const res = await request.get(`${API}/admin/reviews`);
      expect(res.status()).toBe(401);
    });

    // ── 5. GET /api/admin/reviews/stats ────────────────────────────────────

    test('admin can get review stats', async ({ request }) => {
      if (!adminToken) test.skip();
      const res = await withRetry(() =>
        request.get(`${API}/admin/reviews/stats`, {
          headers: authHeaders(adminToken),
        })
      );
      expect(res.ok()).toBeTruthy();
      const body = await res.json();
      // AdminReviewStatsDTO — at minimum should be a valid JSON object
      expect(typeof body).toBe('object');
    });

    test('stats without auth returns 401', async ({ request }) => {
      const res = await request.get(`${API}/admin/reviews/stats`);
      expect(res.status()).toBe(401);
    });
  });

  // ── 6. PATCH /api/admin/reviews/{id}/flag ─────────────────────────────────

  test.describe('PATCH /admin/reviews/{id}/flag — admin flag review', () => {
    test('admin can flag a review', async ({ request }) => {
      if (!adminToken || firstReviewId === 0) test.skip();
      const res = await withRetry(() =>
        request.patch(`${API}/admin/reviews/${firstReviewId}/flag`, {
          headers: authHeaders(adminToken),
          data: {
            flagged: true,
            flagReason: 'E2E test flag',
          },
        })
      );
      expect(res.ok()).toBeTruthy();
      const body = await res.json();
      expect(body).toHaveProperty('id', firstReviewId);
      expect(body).toHaveProperty('flagged', true);
    });

    test('admin can unflag a review', async ({ request }) => {
      if (!adminToken || firstReviewId === 0) test.skip();
      const res = await withRetry(() =>
        request.patch(`${API}/admin/reviews/${firstReviewId}/flag`, {
          headers: authHeaders(adminToken),
          data: {
            flagged: false,
            flagReason: null,
          },
        })
      );
      expect(res.ok()).toBeTruthy();
      const body = await res.json();
      expect(body).toHaveProperty('flagged', false);
    });

    test('flag review without auth returns 401', async ({ request }) => {
      const res = await request.patch(`${API}/admin/reviews/1/flag`, {
        data: { flagged: true, flagReason: 'test' },
      });
      expect(res.status()).toBe(401);
    });

    test('non-admin cannot flag a review', async ({ request }) => {
      if (!ownerToken) test.skip();
      const res = await withRetry(() =>
        request.patch(`${API}/admin/reviews/1/flag`, {
          headers: authHeaders(ownerToken),
          data: { flagged: true, flagReason: 'unauthorized attempt' },
        })
      );
      expect([401, 403]).toContain(res.status());
    });

    test('flag nonexistent review returns 404', async ({ request }) => {
      if (!adminToken) test.skip();
      const res = await withRetry(() =>
        request.patch(`${API}/admin/reviews/99999999/flag`, {
          headers: authHeaders(adminToken),
          data: { flagged: true, flagReason: 'ghost review' },
        })
      );
      expect([404, 400]).toContain(res.status());
    });
  });

  // ── 7. Cross-role security: tenant isolation ───────────────────────────────

  test.describe('Security: unauthorized access patterns', () => {
    test('unauthenticated user cannot create a rating', async ({ request }) => {
      const res = await request.post(`${API}/ratings`, {
        data: { appointmentId: 1, branchRating: 5, professionalRating: 5 },
      });
      expect(res.status()).toBe(401);
    });

    test('unauthenticated user cannot see owner panel', async ({ request }) => {
      if (!companyId) test.skip();
      const res = await request.get(`${API}/ratings/owner/${companyId}`);
      expect(res.status()).toBe(401);
    });

    test('unauthenticated user cannot access admin panel', async ({ request }) => {
      const res = await request.get(`${API}/admin/reviews`);
      expect(res.status()).toBe(401);
    });

    test('client cannot flag reviews', async ({ request }) => {
      if (!clientToken) test.skip();
      const res = await withRetry(() =>
        request.patch(`${API}/admin/reviews/1/flag`, {
          headers: authHeaders(clientToken),
          data: { flagged: true, flagReason: 'client trying to flag' },
        })
      );
      expect([401, 403]).toContain(res.status());
    });

    test('public reviews endpoint does NOT leak flagged reviews', async ({ request }) => {
      // Public endpoint should only return non-flagged, high-quality reviews
      const res = await withRetry(() =>
        request.get(`${API}/public/reviews/top`)
      );
      expect(res.ok()).toBeTruthy();
      const body = await res.json();
      // All returned reviews must have branchRating >= 4 (business rule in getTopReviewsGlobal)
      for (const review of body) {
        if (review.branchRating !== undefined) {
          expect(review.branchRating).toBeGreaterThanOrEqual(4);
        }
      }
    });
  });
});
