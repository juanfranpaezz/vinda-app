import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Admin Reviews Filters + Flag
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: AdminReviewsController
 *   GET   /api/admin/reviews            (with all filter combos)
 *   GET   /api/admin/reviews/stats
 *   PATCH /api/admin/reviews/{id}/flag
 *
 * ADMIN-030: Filter by companyId
 * ADMIN-031: Filter by minRating=1&maxRating=3
 * ADMIN-032: Filter by flagged=true
 * ADMIN-033: PATCH /{id}/flag
 */

const ADMIN_EMAIL = process.env.E2E_ADMIN_EMAIL ?? 'vindaappteam@gmail.com';
const ADMIN_PASSWORD = process.env.E2E_ADMIN_PASSWORD ?? 'REDACTED_DEV_ADMIN_PASSWORD';
const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';

function isUnauthorized(status: number): boolean {
  return status === 401 || status === 403;
}

test.describe('smoke-admin-reviews-filters — AdminReviewsController', () => {
  let adminToken: string;
  let ownerToken: string;
  let firstCompanyId: number;
  let firstReviewId: number;
  let firstReviewWasFlagged: boolean;

  test.beforeAll(async ({ request }) => {
    adminToken = await smokeLogin(request, ADMIN_EMAIL, ADMIN_PASSWORD);
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);

    if (!adminToken) return;

    // Discover first company for company-scoped tests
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

    // Discover first review for flag tests
    const reviewsRes = await request.get('/api/admin/reviews?size=5', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    if (reviewsRes.ok()) {
      const body = await reviewsRes.json();
      const items: Array<{ id: number; flagged?: boolean }> = body.content ?? body;
      if (Array.isArray(items) && items.length > 0) {
        firstReviewId = items[0].id;
        firstReviewWasFlagged = items[0].flagged ?? false;
      }
    }
  });

  // ─── Baseline: no filters ─────────────────────────────────────────────────

  test('ADMIN-030a: GET /admin/reviews (no filters) returns paginated result', async ({ request }) => {
    const res = await request.get('/api/admin/reviews', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('content');
    expect(Array.isArray(body.content)).toBe(true);
    expect(body).toHaveProperty('totalElements');
  });

  // ─── ADMIN-030: Filter by companyId ──────────────────────────────────────

  test('ADMIN-030: Filter reviews by companyId returns 200', async ({ request }) => {
    if (!firstCompanyId) {
      console.warn('ADMIN-030: No company available — skipping');
      return;
    }

    const res = await request.get(`/api/admin/reviews?companyId=${firstCompanyId}`, {
      headers: { Authorization: `Bearer ${adminToken}` },
    });

    expect(res.status(), `Filter by companyId must return 200, got ${res.status()}`).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('content');
    expect(Array.isArray(body.content)).toBe(true);

    // Verify results belong to the requested company
    for (const review of body.content as Array<{ companyId?: number }>) {
      if (review.companyId !== undefined) {
        expect(review.companyId).toBe(firstCompanyId);
      }
    }
  });

  // ─── ADMIN-031: Filter by minRating & maxRating ───────────────────────────

  test('ADMIN-031: Filter by minRating=1&maxRating=3 returns 200', async ({ request }) => {
    const res = await request.get('/api/admin/reviews?minRating=1&maxRating=3', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });

    expect(res.status(), `Filter by rating range must return 200, got ${res.status()}`).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('content');
    expect(Array.isArray(body.content)).toBe(true);

    // All ratings in range [1, 3]
    for (const review of body.content as Array<{ rating?: number }>) {
      if (review.rating !== undefined) {
        expect(review.rating).toBeGreaterThanOrEqual(1);
        expect(review.rating).toBeLessThanOrEqual(3);
      }
    }
  });

  test('ADMIN-031b: Filter by minRating=4&maxRating=5 returns 200', async ({ request }) => {
    const res = await request.get('/api/admin/reviews?minRating=4&maxRating=5', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('content');
  });

  test('ADMIN-031c: minRating=5 (exact match) returns 200', async ({ request }) => {
    const res = await request.get('/api/admin/reviews?minRating=5&maxRating=5', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('content');
  });

  // ─── ADMIN-032: Filter by flagged=true ───────────────────────────────────

  test('ADMIN-032: Filter by flagged=true returns 200', async ({ request }) => {
    const res = await request.get('/api/admin/reviews?flagged=true', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });

    expect(res.status(), `Filter by flagged=true must return 200, got ${res.status()}`).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('content');
    expect(Array.isArray(body.content)).toBe(true);

    // All returned reviews should be flagged
    for (const review of body.content as Array<{ flagged?: boolean }>) {
      if (review.flagged !== undefined) {
        expect(review.flagged).toBe(true);
      }
    }
  });

  test('ADMIN-032b: Filter by flagged=false returns 200', async ({ request }) => {
    const res = await request.get('/api/admin/reviews?flagged=false', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(body).toHaveProperty('content');
  });

  test('ADMIN-032c: flagged=true count <= total reviews count', async ({ request }) => {
    const [flaggedRes, allRes] = await Promise.all([
      request.get('/api/admin/reviews?flagged=true', {
        headers: { Authorization: `Bearer ${adminToken}` },
      }),
      request.get('/api/admin/reviews', {
        headers: { Authorization: `Bearer ${adminToken}` },
      }),
    ]);

    expect(flaggedRes.status()).toBe(200);
    expect(allRes.status()).toBe(200);

    const flaggedBody = await flaggedRes.json();
    const allBody = await allRes.json();

    expect(Number(flaggedBody.totalElements)).toBeLessThanOrEqual(Number(allBody.totalElements));
  });

  // ─── Review stats ─────────────────────────────────────────────────────────

  test('ADMIN-030b: GET /admin/reviews/stats returns 200 with object body', async ({ request }) => {
    const res = await request.get('/api/admin/reviews/stats', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).toBe(200);
    const body = await res.json();
    expect(typeof body).toBe('object');
    expect(body).not.toBeNull();
  });

  // ─── ADMIN-033: PATCH /{id}/flag ──────────────────────────────────────────

  test('ADMIN-033: PATCH /admin/reviews/{id}/flag toggles flagged state', async ({ request }) => {
    if (!firstReviewId) {
      console.warn('ADMIN-033: No review available — skipping');
      return;
    }

    // Flag the review
    const flagRes = await request.patch(`/api/admin/reviews/${firstReviewId}/flag`, {
      headers: {
        Authorization: `Bearer ${adminToken}`,
        'Content-Type': 'application/json',
      },
      data: { flagged: true, flagReason: 'Smoke test flag — please ignore' },
    });

    expect(flagRes.status(), `PATCH /flag must return 200, got ${flagRes.status()}`).toBe(200);
    const flagBody = await flagRes.json();
    expect(flagBody).toHaveProperty('id');
    expect(flagBody.id).toBe(firstReviewId);

    // Restore original state
    await request.patch(`/api/admin/reviews/${firstReviewId}/flag`, {
      headers: {
        Authorization: `Bearer ${adminToken}`,
        'Content-Type': 'application/json',
      },
      data: { flagged: firstReviewWasFlagged, flagReason: firstReviewWasFlagged ? 'Restored' : null },
    });
  });

  test('ADMIN-033b: PATCH flag on non-existent review → 404 not 500', async ({ request }) => {
    const res = await request.patch('/api/admin/reviews/999999999/flag', {
      headers: {
        Authorization: `Bearer ${adminToken}`,
        'Content-Type': 'application/json',
      },
      data: { flagged: true, flagReason: 'Smoke test' },
    });

    expect(res.status(), 'Non-existent review must not return 500').not.toBe(500);
    expect(
      res.status() === 404 || res.status() === 400,
      `Expected 404 or 400, got ${res.status()}`
    ).toBe(true);
  });

  // ─── Access control ───────────────────────────────────────────────────────

  test('ADMIN-030c: Owner cannot access /admin/reviews → 403', async ({ request }) => {
    const res = await request.get('/api/admin/reviews', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(
      isUnauthorized(res.status()),
      `Owner must be denied /admin/reviews (got ${res.status()})`
    ).toBe(true);
  });

  test('ADMIN-033c: Owner cannot flag reviews → 403', async ({ request }) => {
    const res = await request.patch('/api/admin/reviews/1/flag', {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: { flagged: true, flagReason: 'Test' },
    });
    expect(
      isUnauthorized(res.status()),
      `Owner must be denied PATCH /flag (got ${res.status()})`
    ).toBe(true);
  });

  test('ADMIN-030d: Unauthenticated request to /admin/reviews → 401', async ({ request }) => {
    const res = await request.get('/api/admin/reviews');
    expect(res.status()).toBe(401);
  });
});
