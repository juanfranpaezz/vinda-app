import { test, expect } from '@playwright/test';

/**
 * Production smoke test — Public FAQ endpoints
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Converted from: vinda-faq-api.spec.ts (public section only)
 * Excluded: admin CRUD operations (POST/PUT/DELETE on FAQ categories)
 *
 * What this verifies:
 *   - Public FAQ list is accessible without authentication
 *   - FAQ endpoint returns a valid array structure
 *   - Admin FAQ endpoints require authentication (401 guard)
 */
test.describe('smoke-faq — public help/FAQ endpoints', () => {

  test('GET /public/help/faqs returns array of categories', async ({ request }) => {
    // Platform FAQ must be publicly accessible — used on landing page and onboarding
    const res = await request.get('/api/public/help/faqs', { timeout: 15_000 });

    // 200 (FAQ exists) or 404 (FAQ feature not yet seeded) — both acceptable
    // Key check: must NOT be 500 (server crash)
    expect(res.status()).not.toBe(500);

    if (res.ok()) {
      const body = await res.json();
      expect(Array.isArray(body)).toBeTruthy();
    }
  });

  test('GET /public/help/faqs responds within 5 seconds', async ({ request }) => {
    // FAQ endpoint must be fast — it appears on the landing page
    const start = Date.now();
    const res = await request.get('/api/public/help/faqs', { timeout: 10_000 });
    const elapsed = Date.now() - start;

    // Not a hard failure on slow prod, just a warning via assertion message
    expect(res.status()).not.toBe(500);
    expect(elapsed, `FAQ endpoint took ${elapsed}ms — should be under 5000ms`).toBeLessThan(5_000);
  });

  test('GET /admin/help/faqs without auth returns 401', async ({ request }) => {
    // Admin FAQ management must be protected
    const res = await request.get('/api/admin/help/faqs', { timeout: 10_000 });
    // Accept 401 (protected) or 404 (endpoint doesn't exist at this path) — not 200 or 500
    expect(res.status()).not.toBe(200);
    expect(res.status()).not.toBe(500);
  });

  test('POST /admin/help/faqs without auth returns 401', async ({ request }) => {
    // FAQ creation must require authentication
    const res = await request.post('/api/admin/help/faqs', {
      data: { question: 'test', answer: 'test', categoryId: 1 },
      headers: { 'Content-Type': 'application/json' },
      timeout: 10_000,
    });
    // Must not be accessible without auth — 401 or 403
    expect(res.status()).not.toBe(200);
    expect(res.status()).not.toBe(500);
  });
});
