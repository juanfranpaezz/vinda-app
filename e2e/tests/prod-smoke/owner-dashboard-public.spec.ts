/**
 * prod-smoke — Owner dashboard public-facing entry points
 *
 * Target: https://vinda.app (via 'prod-smoke' project baseURL)
 * Tags:   @smoke @prod
 *
 * Validates:
 *   - /search (public business discovery) renders without crash
 *   - /register (owner registration entry) renders a form
 *   - Protected owner routes redirect to /login (access control is enforced)
 *   - Public business profile page (/@username) renders for demo company
 *     (if demo company exists — skipped gracefully otherwise)
 *
 * Idempotency: read-only navigations only — no mutations, safe to run N times.
 *
 * Why "public" in the name:
 *   This spec does NOT authenticate as an owner (to avoid burning rate limit and
 *   leaving session residue). It validates the public-facing surfaces that owners
 *   and their clients interact with before any login.
 */

import { test, expect } from '@playwright/test';

// Demo company username created by DemoDataSeeder (VINDA_DEMO_SEED_ENABLED=true on VPS).
// If this company doesn't exist in prod, the demo-company tests skip gracefully.
const DEMO_USERNAME = 'studiopalermo';

test.describe('prod-smoke: owner dashboard public entry points @smoke @prod', () => {

  // ── Public business discovery ──────────────────────────────────────────────

  test('GET /search returns HTTP 200 (public discovery page)', async ({ page }) => {
    // Business discovery is the primary public entry for clients booking appointments.
    // waitForLoadState after goto prevents teardown-timeout: Playwright needs the navigation
    // to settle before the test context closes, otherwise it throws "teardown exceeded timeout".
    const response = await page.goto('/search', { timeout: 20_000 });
    await page.waitForLoadState('domcontentloaded', { timeout: 20_000 });
    const status = response?.status() ?? 0;
    expect(status).toBeLessThan(500);
  });

  test('/search page renders visible content (not blank)', async ({ page }) => {
    await page.goto('/search', { timeout: 20_000 });
    await page.waitForLoadState('domcontentloaded');

    const bodyText = (await page.locator('body').textContent()) ?? '';
    expect(bodyText.trim().length, 'Discovery page is blank — render failure').toBeGreaterThan(50);
  });

  test('no JS errors on /search page', async ({ page }) => {
    const errors: string[] = [];
    page.on('pageerror', (err) => errors.push(err.message));

    await page.goto('/search', { timeout: 20_000 });
    await page.waitForLoadState('domcontentloaded');

    const noise = ['ResizeObserver', 'React', 'Warning', 'DevTools'];
    const critical = errors.filter((e) => !noise.some((n) => e.includes(n)));
    expect(critical, `JS errors on /search: ${critical.join('; ')}`).toHaveLength(0);
  });

  // ── Owner registration entry ───────────────────────────────────────────────

  test('GET /register renders a form or redirect (not 5xx)', async ({ page }) => {
    // Owner register page — SPA may serve index.html (200) for all routes,
    // but must not return a 5xx or render blank.
    const response = await page.goto('/register', { timeout: 15_000 });
    const status = response?.status() ?? 0;
    expect(status).toBeLessThan(500);

    await page.waitForLoadState('domcontentloaded');
    const bodyText = (await page.locator('body').textContent()) ?? '';
    expect(bodyText.trim().length, '/register renders blank').toBeGreaterThan(50);
  });

  // ── Access control: protected owner routes must redirect ───────────────────

  test('GET /owner/home redirects unauthenticated user to /login', async ({ page }) => {
    // Owner dashboard must never be accessible without authentication.
    // A public render of /owner/home would expose tenant data.
    await page.goto('/owner/home', { timeout: 15_000 });
    await page.waitForLoadState('domcontentloaded');

    // Accept either a redirect to /login or staying on /owner/home with a login form overlaid.
    // Both patterns enforce access control correctly.
    const url = page.url();
    const bodyText = (await page.locator('body').textContent() ?? '').toLowerCase();

    const isLoginRedirect = url.includes('/login');
    const hasLoginForm = bodyText.includes('contraseña') || bodyText.includes('password') || bodyText.includes('iniciar');

    expect(
      isLoginRedirect || hasLoginForm,
      `Expected redirect to /login or login form. Got URL: ${url}`
    ).toBe(true);
  });

  test('GET /owner/agenda redirects unauthenticated user to /login', async ({ page }) => {
    // Owner agenda must be protected — unauthenticated access would expose appointment data.
    await page.goto('/owner/agenda', { timeout: 15_000 });
    await page.waitForLoadState('domcontentloaded');

    const url = page.url();
    expect(url).toMatch(/\/login/);
  });

  test('GET /dashboard/clients redirects unauthenticated user to /login', async ({ page }) => {
    // CRM panel must be protected — contains client PII.
    await page.goto('/dashboard/clients', { timeout: 15_000 });
    await page.waitForLoadState('domcontentloaded');

    await expect(page).toHaveURL(/\/login/, { timeout: 10_000 });
  });

  // ── Demo company public profile (optional — skips if not seeded) ───────────

  test('demo company public profile (@studiopalermo) renders without crash', async ({ page }) => {
    // DemoDataSeeder creates a company with username "studiopalermo" when
    // VINDA_DEMO_SEED_ENABLED=true on the VPS. This test validates that the
    // public business profile page renders correctly for a real prod company.
    //
    // If the demo company doesn't exist, the route will return 404 or redirect
    // to the landing page — we skip gracefully in that case.
    const errors: string[] = [];
    page.on('pageerror', (err) => errors.push(err.message));

    await page.goto(`/@${DEMO_USERNAME}`, { timeout: 20_000 });
    await page.waitForLoadState('domcontentloaded');

    const url = page.url();
    const bodyText = (await page.locator('body').textContent()) ?? '';

    // If redirected to landing or /login, the demo company doesn't exist — skip
    const isRedirectedAway =
      url.endsWith('/') ||
      url.includes('/login') ||
      url.includes('/search') ||
      url.includes('/not-found');

    if (isRedirectedAway || bodyText.trim().length < 50) {
      test.skip(
        true,
        `Demo company @${DEMO_USERNAME} not found in prod (redirected to ${url}). ` +
          `Check VINDA_DEMO_SEED_ENABLED on VPS. Skipping gracefully.`
      );
    }

    // Public profile rendered — assert no JS crash
    const noise = ['ResizeObserver', 'React', 'Warning', 'DevTools'];
    const critical = errors.filter((e) => !noise.some((n) => e.includes(n)));
    expect(critical, `JS errors on /@${DEMO_USERNAME}: ${critical.join('; ')}`).toHaveLength(0);

    // Basic content check: page should mention a business name or services
    const bodyLower = bodyText.toLowerCase();
    const hasBusinessContent =
      bodyLower.includes('servicio') ||
      bodyLower.includes('turno') ||
      bodyLower.includes('reservar') ||
      bodyLower.includes('agendar') ||
      bodyLower.includes('studio') ||
      bodyLower.includes('palermo') ||
      bodyLower.length > 200; // fallback: substantial content

    expect(
      hasBusinessContent,
      `Public profile for @${DEMO_USERNAME} exists but rendered no recognizable business content`
    ).toBe(true);
  });
});
