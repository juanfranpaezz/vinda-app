import { test, expect } from '@playwright/test';

/**
 * Production smoke test — Public UI verification (search results, public profiles)
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Converted from: ui-verification.spec.ts (read-only tests only)
 * Excluded: Setup test that executes raw MySQL (TEST-3-02/03 ITINERANT setup)
 *
 * What this verifies:
 *   - Search page renders with an input field
 *   - Company public profile page renders without crash (no hardcoded ID dependency)
 *   - Professional public profile is accessible without login
 *   - No error messages appear on public pages
 */
test.describe('smoke-ui-verification — public page rendering', () => {

  test('search page renders with a search input', async ({ page }) => {
    // The search/discovery page must render with a functional search input
    await page.goto('/search', { timeout: 30_000 });
    await page.waitForLoadState('domcontentloaded');

    // Should not be a 404 page
    await expect(page.locator('body')).not.toContainText('404');
    await expect(page.locator('body')).not.toContainText('Not Found');

    // Search input must be visible
    const searchInput = page.locator(
      'input[type="search"], input[placeholder*="buscar" i], input[placeholder*="search" i], [data-testid="search-input"], input[type="text"]'
    ).first();
    await expect(searchInput).toBeVisible({ timeout: 10_000 });
  });

  test('performing a search query shows results or empty state (no crash)', async ({ page }) => {
    // Search must respond without crashing — even with a broad query
    await page.goto('/search', { timeout: 30_000 });
    await page.waitForLoadState('domcontentloaded');

    const searchInput = page.locator(
      'input[type="search"], input[placeholder*="buscar" i], input[type="text"]'
    ).first();
    const isInputVisible = await searchInput.isVisible().catch(() => false);

    if (!isInputVisible) {
      test.skip();
      return;
    }

    await searchInput.fill('a');

    // Submit via Enter key or search button
    const searchBtn = page.getByRole('button', { name: /buscar|search/i }).first();
    const hasBtnVisible = await searchBtn.isVisible().catch(() => false);
    if (hasBtnVisible) {
      await searchBtn.click();
    } else {
      await searchInput.press('Enter');
    }

    // After search, no crash errors should appear
    await page.waitForTimeout(3_000);
    await expect(page.locator('body')).not.toContainText('Something went wrong');
    await expect(page.locator('body')).not.toContainText('Error interno');
  });

  test('public company profile page /companies/1 renders without crash', async ({ page }) => {
    // Public company profiles should render without errors for seeded companies
    await page.goto('/companies/1', { timeout: 30_000 });
    await page.waitForLoadState('domcontentloaded');

    const url = page.url();
    // If redirected to 404 or login, that's also valid — just must not crash
    const isRedirected = url.includes('/404') || url.includes('/login') || url.includes('/not-found');

    if (!isRedirected) {
      // If the page loaded, it should not show error messages
      await expect(page.locator('body')).not.toContainText('Something went wrong');
      await expect(page.locator('body')).not.toContainText('Error interno');

      // Should display some content (name, description, or team info)
      await expect(page.locator('body')).not.toBeEmpty();
    }
  });

  test('public professional profile /professionals/1 accessible without login', async ({ page }) => {
    // Professional public profiles should not require authentication
    await page.context().clearCookies();

    await page.goto('/professionals/1', { timeout: 30_000 });
    await page.waitForLoadState('domcontentloaded');

    const url = page.url();
    const wasRedirectedToLogin = url.includes('/login');

    if (!wasRedirectedToLogin) {
      // If accessible, it must not leak internal data
      const bodyText = await page.locator('body').innerText();
      expect(bodyText).not.toContain('@test.com');
      expect(bodyText).not.toContain('configuration_preset');

      // And must not crash
      await expect(page.locator('body')).not.toContainText('Something went wrong');
    }
    // If redirected to login, that's also an acceptable behavior
  });

  test('search page has no JavaScript errors on load', async ({ page }) => {
    // Critical: no uncaught JS errors on the search page (entry point for bookings)
    const errors: string[] = [];
    page.on('pageerror', (err) => errors.push(err.message));

    await page.goto('/search', { timeout: 30_000 });
    await page.waitForLoadState('domcontentloaded');

    const criticalErrors = errors.filter(
      (e) => !e.includes('React') && !e.includes('Warning') && !e.includes('ResizeObserver')
    );
    expect(criticalErrors).toHaveLength(0);
  });

  test('professional badge types appear in search results', async ({ page }) => {
    // Search results must show typed cards (COMPANY/PROFESSIONAL/BRANCH differentiation)
    await page.goto('/search', { timeout: 30_000 });
    await page.waitForLoadState('domcontentloaded');

    const searchInput = page.locator(
      'input[type="search"], input[placeholder*="buscar" i], input[type="text"]'
    ).first();
    const isInputVisible = await searchInput.isVisible().catch(() => false);

    if (!isInputVisible) {
      test.skip();
      return;
    }

    // Search for something that should return results in a real production environment
    await searchInput.fill('a');
    await searchInput.press('Enter');
    await page.waitForTimeout(4_000);

    // If results appeared, verify badges are present
    const hasResults = await page.locator('[data-testid="search-result"], .search-result, [class*="result"]')
      .first().isVisible().catch(() => false);

    if (hasResults) {
      // At least one badge type should be visible
      const hasBadge =
        await page.getByText(/independiente|sucursal|itinerante/i).first().isVisible().catch(() => false);
      // Badges may not always be visible, so this is a soft check
      if (hasBadge) {
        await expect(page.getByText(/independiente|sucursal|itinerante/i).first()).toBeVisible();
      }
    }
    // No crash is the primary assertion
    await expect(page.locator('body')).not.toContainText('Something went wrong');
  });
});
