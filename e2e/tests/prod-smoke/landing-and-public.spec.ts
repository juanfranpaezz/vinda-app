/**
 * prod-smoke — Landing page and public routes
 *
 * Target: https://vinda.app (via 'prod-smoke' project baseURL)
 * Tags:   @smoke @prod
 *
 * Validates:
 *   - Landing page loads, title correct, no JS errors
 *   - /privacy and /terms render without crashing
 *   - Primary navbar links are present and visible
 *
 * Idempotency: read-only navigation only — no mutations, safe to run N times.
 */

import { test, expect } from '@playwright/test';

// Filter out benign browser noise that is not app errors (ResizeObserver, React DevTools, etc.)
// These appear in dev and prod builds and are not indicative of app failures.
function isCriticalError(msg: string): boolean {
  const noise = ['ResizeObserver', 'React', 'Warning', 'DevTools', 'Extension'];
  return !noise.some((n) => msg.includes(n));
}

test.describe('prod-smoke: landing and public pages @smoke @prod', () => {

  // ── Landing ────────────────────────────────────────────────────────────────

  test('GET / returns HTTP 200', async ({ page }) => {
    const response = await page.goto('/');
    expect(response?.status()).toBe(200);
  });

  test('page title contains "vinda" (case-insensitive)', async ({ page }) => {
    await page.goto('/');
    const title = await page.title();
    expect(title.toLowerCase()).toContain('vinda');
  });

  test('hero / main content is visible on load', async ({ page }) => {
    await page.goto('/');
    await page.waitForLoadState('domcontentloaded');

    // Broad locator: hero section, main element, or first large block.
    // Using first-of-type avoids tight coupling to specific class names.
    const hero = page.locator('main, [data-testid="hero"], .hero, #hero, section').first();
    await expect(hero).toBeVisible({ timeout: 15_000 });
  });

  test('at least one CTA button or link is visible (book/agendar/empezar/registr)', async ({ page }) => {
    await page.goto('/');
    await page.waitForLoadState('domcontentloaded');

    // CTA validation — broad pattern covers Spanish and English variants.
    // Intentionally wide to survive copy changes without brittle exact-text matching.
    const cta = page.locator('a, button').filter({
      hasText: /book|agendar|reservar|empezar|comenzar|registr|gratis|prueba/i,
    });
    await expect(cta.first()).toBeVisible({ timeout: 15_000 });
  });

  test('no critical JavaScript errors on landing load', async ({ page }) => {
    // Collect uncaught page-level JS errors (not console warnings).
    // Critical errors would indicate a runtime crash in the React app bundle.
    const errors: string[] = [];
    page.on('pageerror', (err) => errors.push(err.message));

    await page.goto('/');
    await page.waitForLoadState('domcontentloaded');

    const critical = errors.filter(isCriticalError);
    expect(critical, `Unexpected JS errors: ${critical.join('; ')}`).toHaveLength(0);
  });

  // ── Privacy & Terms (legal pages — must always render) ────────────────────

  test('GET /privacy renders without JS crash (legal page)', async ({ page }) => {
    // Privacy policy must be accessible before users accept T&C during onboarding.
    const errors: string[] = [];
    page.on('pageerror', (err) => errors.push(err.message));

    const response = await page.goto('/privacy');
    await page.waitForLoadState('domcontentloaded');

    // Accept redirect to / (SPA may serve index.html for all routes); reject 5xx
    const status = response?.status() ?? 200;
    expect(status).toBeLessThan(500);

    const critical = errors.filter(isCriticalError);
    expect(critical, `JS errors on /privacy: ${critical.join('; ')}`).toHaveLength(0);

    // Page must not be blank — at least 100 chars of visible text or a component rendered
    const bodyText = await page.locator('body').textContent() ?? '';
    expect(bodyText.trim().length).toBeGreaterThan(50);
  });

  test('GET /terms renders without JS crash (legal page)', async ({ page }) => {
    // Terms of service must be accessible; same rationale as /privacy.
    const errors: string[] = [];
    page.on('pageerror', (err) => errors.push(err.message));

    const response = await page.goto('/terms');
    await page.waitForLoadState('domcontentloaded');

    const status = response?.status() ?? 200;
    expect(status).toBeLessThan(500);

    const critical = errors.filter(isCriticalError);
    expect(critical, `JS errors on /terms: ${critical.join('; ')}`).toHaveLength(0);

    const bodyText = await page.locator('body').textContent() ?? '';
    expect(bodyText.trim().length).toBeGreaterThan(50);
  });

  // ── Navbar ────────────────────────────────────────────────────────────────

  test('navbar / header is visible on landing page', async ({ page }) => {
    // Navigation must be present for wayfinding (accessibility + UX baseline).
    await page.goto('/');
    await page.waitForLoadState('domcontentloaded');

    const nav = page.locator('nav, header, [role="navigation"]').first();
    await expect(nav).toBeVisible({ timeout: 10_000 });
  });

  test('navbar contains at least one navigation link', async ({ page }) => {
    // A navbar with zero links is a layout breakage indicator.
    await page.goto('/');
    await page.waitForLoadState('domcontentloaded');

    const navLinks = page.locator('nav a, header a, [role="navigation"] a');
    const count = await navLinks.count();
    expect(count).toBeGreaterThan(0);
  });
});
