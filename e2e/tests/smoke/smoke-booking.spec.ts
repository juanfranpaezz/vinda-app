import { test, expect } from '@playwright/test';

/**
 * Production smoke test — Booking/search entry point
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * This test is intentionally lenient — it just verifies the booking
 * discovery flow entry point renders without crashing.
 */
test.describe('smoke-booking — public booking flow entry', () => {
  test('booking/search page renders', async ({ page }) => {
    // Try common booking entry points
    const paths = ['/', '/buscar', '/search', '/book', '/explorar', '/explore'];
    let foundValidPage = false;

    for (const path of paths) {
      const response = await page.goto(path);
      const status = response?.status() ?? 500;

      if (status >= 200 && status < 400) {
        foundValidPage = true;
        break;
      }
    }

    expect(foundValidPage).toBe(true);
  });

  test('page does not crash (no 500 error)', async ({ page }) => {
    const response = await page.goto('/');
    const status = response?.status() ?? 500;

    // Anything under 500 is acceptable (404 might be expected for some routes)
    expect(status).toBeLessThan(500);
  });

  test('search or services visible on landing', async ({ page }) => {
    await page.goto('/');
    await page.waitForLoadState('domcontentloaded');

    // Look for search input OR service/business listing
    const searchInput = page.locator(
      'input[type="search"], input[placeholder*="buscar" i], input[placeholder*="search" i], [data-testid="search-input"]'
    );
    const serviceList = page.locator(
      '[data-testid="services-list"], [data-testid="businesses-list"], .services, .businesses, ul, [role="list"]'
    );

    // At least one should be visible (or we're on a landing page which is fine)
    const searchVisible = await searchInput.first().isVisible().catch(() => false);
    const listVisible = await serviceList.first().isVisible().catch(() => false);

    // Landing page with CTA is also valid
    const ctaVisible = await page
      .locator('a, button')
      .filter({ hasText: /reservar|agendar|book|empezar/i })
      .first()
      .isVisible()
      .catch(() => false);

    expect(searchVisible || listVisible || ctaVisible).toBe(true);
  });
});
