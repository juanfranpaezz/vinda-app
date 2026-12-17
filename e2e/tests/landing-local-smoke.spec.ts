import { test, expect } from '@playwright/test';

/**
 * Local landing smoke test — verifies tonight's landing page changes.
 * Target: http://localhost:3000 (NO production traffic)
 * Run: cd e2e && npx playwright test tests/landing-local-smoke.spec.ts --project=api
 */
test.describe('Landing page — local smoke (2026-04-11 changes)', () => {
  test.beforeEach(async ({ page }) => {
    await page.goto('http://localhost:3000/');
    await page.waitForLoadState('domcontentloaded');
  });

  test('1. Page loads with HTTP 200', async ({ page }) => {
    const response = await page.goto('http://localhost:3000/');
    expect(response?.status()).toBe(200);
  });

  test('2. H1 contains "Turnos inteligentes para tu negocio"', async ({ page }) => {
    const h1 = page.locator('h1');
    await expect(h1.first()).toBeVisible({ timeout: 10_000 });
    const text = await h1.first().textContent();
    expect(text?.toLowerCase()).toContain('turnos inteligentes');
  });

  test('3. Subtitle contains "Recepcionista AI por WhatsApp"', async ({ page }) => {
    // Wait for React to finish rendering (loading spinner disappears, real content appears)
    await page.locator('text=Recepcionista AI por WhatsApp').first().waitFor({ state: 'attached', timeout: 15_000 });
    const match = page.locator('text=Recepcionista AI por WhatsApp').first();
    await expect(match).toBeAttached();
  });

  test('4. Hero stat mentions "Claude"', async ({ page }) => {
    // Wait for hero stats to render (they appear after loading spinner)
    await page.locator('text=Claude').first().waitFor({ state: 'attached', timeout: 15_000 });
    const match = page.locator('text=Claude').first();
    await expect(match).toBeAttached();
  });

  test('5. Footer contains "Powered by Claude AI"', async ({ page }) => {
    const footer = page.locator('footer');
    await expect(footer.first()).toBeVisible({ timeout: 10_000 });
    const footerText = await footer.first().textContent();
    expect(footerText).toContain('Powered by Claude AI');
  });

  test('6. Page load time < 3s', async ({ page }) => {
    const start = Date.now();
    await page.goto('http://localhost:3000/');
    await page.waitForLoadState('domcontentloaded');
    const elapsed = Date.now() - start;
    expect(elapsed).toBeLessThan(3000);
  });
});
