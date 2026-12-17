import { test, expect } from '@playwright/test';

/**
 * Production smoke test — Landing page
 * Target: https://vinda.app (via 'smoke' project baseURL)
 */
test.describe('smoke-landing — production landing page', () => {
  test('page loads successfully (HTTP 200)', async ({ page }) => {
    const response = await page.goto('/');
    expect(response?.status()).toBe(200);
  });

  test('title contains VINDA', async ({ page }) => {
    await page.goto('/');
    const title = await page.title();
    expect(title.toLowerCase()).toContain('vinda');
  });

  test('CTA button is visible (book/agendar/reservar)', async ({ page }) => {
    await page.goto('/');
    await page.waitForLoadState('domcontentloaded');

    // Look for any booking-related CTA
    const ctaLocator = page.locator('a, button').filter({
      hasText: /book|agendar|reservar|empezar|comenzar|registr/i,
    });

    await expect(ctaLocator.first()).toBeVisible({ timeout: 10_000 });
  });

  test('hero section is visible', async ({ page }) => {
    await page.goto('/');
    await page.waitForLoadState('domcontentloaded');

    // Hero section — look for common patterns
    const heroLocator = page.locator(
      'section:first-of-type, [data-testid="hero"], .hero, #hero, main > div:first-child'
    );

    await expect(heroLocator.first()).toBeVisible({ timeout: 10_000 });
  });

  test('no JS console errors on load', async ({ page }) => {
    const errors: string[] = [];
    page.on('pageerror', (err) => errors.push(err.message));

    await page.goto('/');
    await page.waitForLoadState('domcontentloaded');

    // Allow React dev warnings but not actual errors
    const criticalErrors = errors.filter(
      (e) => !e.includes('React') && !e.includes('Warning')
    );
    expect(criticalErrors).toHaveLength(0);
  });
});
