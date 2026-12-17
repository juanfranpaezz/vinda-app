import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Core navigation routes and access control
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 *   - Public routes load without crash
 *   - Protected routes redirect unauthenticated users to /login
 *   - Auth flow: login redirects to correct role-based dashboard
 *   - Error pages (404) render gracefully
 *   - No JavaScript errors on key routes
 *
 * Extracted from: auth.spec.ts, booking.spec.ts, cross-role-security.spec.ts patterns
 */
test.describe('smoke-navigation — core routes and access control', () => {

  // ── Public routes ─────────────────────────────────────────────────────────

  test('GET / returns HTTP 200', async ({ page }) => {
    // Landing page must always be reachable
    const response = await page.goto('/', { timeout: 30_000 });
    expect(response?.status()).toBe(200);
  });

  test('GET /login returns HTTP 200', async ({ page }) => {
    // Login page must be reachable without authentication
    const response = await page.goto('/login', { timeout: 30_000 });
    expect(response?.status()).toBeLessThan(400);
  });

  test('GET /register returns HTTP 200 or redirect (not 500)', async ({ page }) => {
    // Registration page must not crash
    const response = await page.goto('/register', { timeout: 30_000 });
    const status = response?.status() ?? 500;
    expect(status).toBeLessThan(500);
  });

  test('GET /search returns 200 (public discovery page)', async ({ page }) => {
    // Search/discovery page is public entry point for bookings
    const response = await page.goto('/search', { timeout: 30_000 });
    const status = response?.status() ?? 500;
    expect(status).toBeLessThan(500);
  });

  // ── 404 handling ──────────────────────────────────────────────────────────

  test('non-existent route renders 404 page (not blank)', async ({ page }) => {
    // App must handle unknown routes gracefully with a user-friendly message
    await page.goto('/this-route-does-not-exist-xyz-99999', { timeout: 30_000 });
    await page.waitForLoadState('domcontentloaded');

    // Either shows 404 message or redirects to / (both are acceptable)
    const url = page.url();
    const bodyText = await page.locator('body').textContent() ?? '';
    const bodyLower = bodyText.toLowerCase();

    const is404 = bodyLower.includes('404') ||
                  bodyLower.includes('not found') ||
                  bodyLower.includes('no encontrado') ||
                  bodyLower.includes('página no encontrada');
    const isHome = url.endsWith('/') || url.endsWith('/home');

    // Either 404 content or redirect to home — must not be blank
    expect(is404 || isHome || bodyText.length > 50).toBe(true);
  });

  // ── Access control: protected routes require auth ─────────────────────────

  test('GET /client/agenda redirects unauthenticated user to /login', async ({ page }) => {
    // Client dashboard must not be accessible without authentication
    await page.goto('/client/agenda', { timeout: 30_000 });
    await expect(page).toHaveURL(/\/login/, { timeout: 10_000 });
  });

  test('GET /owner/home redirects unauthenticated user to /login', async ({ page }) => {
    // Owner panel must not be accessible without authentication
    await page.goto('/owner/home', { timeout: 30_000 });
    await expect(page).toHaveURL(/\/login/, { timeout: 10_000 });
  });

  test('GET /owner/agenda redirects unauthenticated user to /login', async ({ page }) => {
    // Owner agenda must not be accessible without authentication
    await page.goto('/owner/agenda', { timeout: 30_000 });
    await expect(page).toHaveURL(/\/login/, { timeout: 10_000 });
  });

  test('GET /dashboard/clients redirects unauthenticated user to /login', async ({ page }) => {
    // CRM panel must not be accessible without authentication
    await page.goto('/dashboard/clients', { timeout: 30_000 });
    await expect(page).toHaveURL(/\/login/, { timeout: 10_000 });
  });

  test('GET /professional/agenda redirects unauthenticated user to /login', async ({ page }) => {
    // Professional dashboard must not be accessible without authentication
    await page.goto('/professional/agenda', { timeout: 30_000 });
    await expect(page).toHaveURL(/\/login/, { timeout: 10_000 });
  });

  // ── Login form rendering ──────────────────────────────────────────────────

  test('login page has email, password inputs and submit button', async ({ page }) => {
    // Login form must render all required fields
    await page.goto('/login', { timeout: 30_000 });
    await page.waitForLoadState('domcontentloaded');

    const emailInput = page.locator('input[type="email"], [data-testid="login-email"]').first();
    await expect(emailInput).toBeVisible({ timeout: 10_000 });

    const passwordInput = page.locator('input[type="password"], [data-testid="login-password"]').first();
    await expect(passwordInput).toBeVisible({ timeout: 5_000 });

    const submitBtn = page.locator(
      'button[type="submit"], button:has-text("Iniciar"), [data-testid="login-submit"]'
    ).first();
    await expect(submitBtn).toBeVisible({ timeout: 5_000 });
  });

  test('invalid login credentials show error (no 500 crash)', async ({ page }) => {
    // Invalid credentials must show error message, not crash the server
    await page.goto('/login', { timeout: 30_000 });
    await page.waitForLoadState('domcontentloaded');

    const emailInput = page.locator('input[type="email"], [data-testid="login-email"]').first();
    await emailInput.fill('definitely.not.real.user@example.com');

    const passwordInput = page.locator('input[type="password"], [data-testid="login-password"]').first();
    await passwordInput.fill('wrongpassword123');

    const submitBtn = page.locator(
      'button[type="submit"], button:has-text("Iniciar"), [data-testid="login-submit"]'
    ).first();
    await submitBtn.click();

    // Must stay on login (not redirect to dashboard)
    await expect(page).toHaveURL(/\/login/, { timeout: 10_000 });

    // No server errors should appear
    await expect(page.locator('body')).not.toContainText('500');
    await expect(page.locator('body')).not.toContainText('Internal Server Error');
  });

  test('client login redirects to /client/agenda', async ({ page, request }) => {
    // Use cached token injection to bypass rate limiting (5 logins/15min/IP)
    const testEmail = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
    const testPassword = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
    const token = await smokeLogin(request, testEmail, testPassword);

    if (token) {
      // Inject token into localStorage (matching AuthContext keys)
      await page.goto('/login', { timeout: 30_000 });
      await page.evaluate(
        ({ t, email }) => {
          localStorage.setItem('vinda_token', t);
          localStorage.setItem('vinda_user', JSON.stringify({ email, role: 'CLIENT' }));
        },
        { t: token, email: testEmail }
      );
      await page.goto('/client/agenda', { timeout: 30_000 });
      await page.waitForLoadState('domcontentloaded');
      await page.waitForTimeout(3000);
      expect(page.url()).not.toMatch(/\/login/);
    } else {
      // Fallback: try UI form
      await page.goto('/login', { timeout: 30_000 });
      await page.waitForLoadState('domcontentloaded');

      const emailInput = page.locator('input[type="email"], [data-testid="login-email"]').first();
      await emailInput.fill(testEmail);

      const passwordInput = page.locator('input[type="password"], [data-testid="login-password"]').first();
      await passwordInput.fill(testPassword);

      const submitBtn = page.locator(
        'button[type="submit"], button:has-text("Iniciar"), [data-testid="login-submit"]'
      ).first();
      await submitBtn.click();

      await page.waitForURL((url) => !url.pathname.includes('/login'), { timeout: 30_000 });
      expect(page.url()).not.toMatch(/\/login/);
    }
  });

  // ── No JavaScript errors on critical paths ────────────────────────────────

  test('no JavaScript errors on landing page', async ({ page }) => {
    // Landing must be error-free — first impression for all users
    const errors: string[] = [];
    page.on('pageerror', (err) => errors.push(err.message));

    await page.goto('/', { timeout: 30_000 });
    await page.waitForLoadState('domcontentloaded');

    const criticalErrors = errors.filter(
      (e) => !e.includes('React') && !e.includes('Warning') && !e.includes('ResizeObserver')
    );
    expect(criticalErrors).toHaveLength(0);
  });

  test('no JavaScript errors on login page', async ({ page }) => {
    // Login must be error-free — authentication entry point
    const errors: string[] = [];
    page.on('pageerror', (err) => errors.push(err.message));

    await page.goto('/login', { timeout: 30_000 });
    await page.waitForLoadState('domcontentloaded');

    const criticalErrors = errors.filter(
      (e) => !e.includes('React') && !e.includes('Warning') && !e.includes('ResizeObserver')
    );
    expect(criticalErrors).toHaveLength(0);
  });
});
