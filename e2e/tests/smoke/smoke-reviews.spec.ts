import { test, expect } from '@playwright/test';

/**
 * Production smoke test — Reviews public endpoints and security guards
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Converted from: reviews.spec.ts (read-only sections only)
 * Excluded: POST /ratings (creates data), PATCH /admin/reviews/{id}/flag (modifies data)
 *
 * What this verifies:
 *   - Public reviews endpoints are accessible without auth
 *   - Auth guards work correctly (401 on protected endpoints)
 *   - Response structure matches expected DTO shape
 */
test.describe('smoke-reviews — public reviews API', () => {

  // ── Public reviews (no auth) ──────────────────────────────────────────────

  test('GET /public/reviews/top returns array', async ({ request }) => {
    // Top reviews are publicly accessible — no login required
    const res = await request.get('/api/public/reviews/top', { timeout: 15_000 });
    expect(res.ok()).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body)).toBeTruthy();
  });

  test('GET /public/reviews/top returns reviews with required fields', async ({ request }) => {
    // Each public review must have at minimum reviewText and branchRating
    const res = await request.get('/api/public/reviews/top', { timeout: 15_000 });
    expect(res.ok()).toBeTruthy();
    const body = await res.json();
    if ((body as unknown[]).length > 0) {
      const review = (body as Record<string, unknown>[])[0];
      expect(review).toHaveProperty('reviewText');
      expect(review).toHaveProperty('branchRating');
    }
  });

  test('GET /public/reviews/top respects ?limit=1 param', async ({ request }) => {
    // Limit param must be honored to prevent excessive data on landing page
    const res = await request.get('/api/public/reviews/top?limit=1', { timeout: 10_000 });
    expect(res.ok()).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body)).toBeTruthy();
    expect((body as unknown[]).length).toBeLessThanOrEqual(1);
  });

  test('GET /public/reviews/top caps limit at 10 even if 999 is requested', async ({ request }) => {
    // Backend must enforce max limit — prevents data scraping
    const res = await request.get('/api/public/reviews/top?limit=999', { timeout: 10_000 });
    expect(res.ok()).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body)).toBeTruthy();
    expect((body as unknown[]).length).toBeLessThanOrEqual(10);
  });

  test('GET /public/reviews/top only returns high-quality reviews (branchRating >= 4)', async ({ request }) => {
    // Business rule: public reviews must be 4+ stars — no negative reviews on landing
    const res = await request.get('/api/public/reviews/top', { timeout: 10_000 });
    expect(res.ok()).toBeTruthy();
    const body = await res.json();
    for (const review of body as { branchRating?: number }[]) {
      if (review.branchRating !== undefined) {
        expect(review.branchRating).toBeGreaterThanOrEqual(4);
      }
    }
  });

  test('GET /public/reviews/company/999999/top returns empty array or 404', async ({ request }) => {
    // Non-existent company should not crash the server
    const res = await request.get('/api/public/reviews/company/999999/top', { timeout: 10_000 });
    expect([200, 404]).toContain(res.status());
    if (res.status() === 200) {
      const body = await res.json();
      expect(Array.isArray(body)).toBeTruthy();
    }
  });

  // ── Auth guards (verify 401 is returned, no data leak) ────────────────────

  test('POST /ratings without auth returns 401 (not 500)', async ({ request }) => {
    // Unauthenticated rating creation must be blocked — not allowed to create data
    const res = await request.post('/api/ratings', {
      data: { appointmentId: 1, branchRating: 4 },
      headers: { 'Content-Type': 'application/json' },
      timeout: 10_000,
    });
    // Accept 401 (unauthorized) — must NOT be 500 (server error)
    expect(res.status()).toBe(401);
  });

  test('GET /ratings/owner/1 without auth returns 401', async ({ request }) => {
    // Owner review panel must be protected
    const res = await request.get('/api/ratings/owner/1', { timeout: 10_000 });
    expect(res.status()).toBe(401);
  });

  test('GET /admin/reviews without auth returns 401', async ({ request }) => {
    // Admin panel must reject unauthenticated access
    const res = await request.get('/api/admin/reviews', { timeout: 10_000 });
    expect(res.status()).toBe(401);
  });

  test('GET /admin/reviews/stats without auth returns 401', async ({ request }) => {
    // Admin stats must be protected
    const res = await request.get('/api/admin/reviews/stats', { timeout: 10_000 });
    expect(res.status()).toBe(401);
  });
});
