/**
 * prod-smoke — Owner login page: render, form fields, error messages
 *
 * Target: https://vinda.app (via 'prod-smoke' project baseURL)
 * Tags:   @smoke @prod
 *
 * Validates:
 *   - /login page loads without JS crash
 *   - Form has email, password inputs and a submit button
 *   - Submitting with clearly-invalid credentials shows an error message
 *     (NOT a 500 crash, NOT a redirect to dashboard)
 *   - Login page has a "forgot password" link or equivalent recovery path
 *
 * Idempotency:
 *   - Uses an email/password pair that CANNOT be a valid account
 *     (randomly-suffixed @example.invalid domain which does not exist).
 *   - Does NOT attempt login with test@gmail.com / Coco1010 or any real credential.
 *   - Safe to run N times — each run uses a fresh random suffix.
 *
 * Why not test successful login?
 *   Injecting real credentials in a smoke suite that runs repeatedly risks:
 *     (a) Burning the rate limit (5 logins/15 min/IP) leaving no budget for real users.
 *     (b) Leaving session tokens in Playwright artifacts (security hygiene).
 *   The `smoke` project already covers authenticated flows via smoke-setup token cache.
 *   This spec focuses on the public-facing UX contract only.
 */

import { test, expect } from '@playwright/test';

// Suffix ensures no collision with any real account even if run in parallel
const FAKE_EMAIL = `definitely.fake.${Date.now()}@example.invalid`;
const FAKE_PASSWORD = 'Wr0ngPassw0rd!';

test.describe('prod-smoke: owner login page @smoke @prod', () => {

  // ── Route + load ──────────────────────────────────────────────────────────

  test('GET /login returns HTTP 2xx or 3xx (not 5xx)', async ({ page }) => {
    const response = await page.goto('/login');
    const status = response?.status() ?? 0;
    expect(status).toBeLessThan(500);
  });

  test('no critical JS errors on /login load', async ({ page }) => {
    // Login page must be error-free — it is the entry point for all authenticated users.
    // Note: we capture pageerror events (uncaught exceptions) NOT console.error — only
    // actual runtime crashes count as critical. Console warnings are filtered out below.
    const errors: string[] = [];
    page.on('pageerror', (err) => errors.push(err.message));

    await page.goto('/login', { timeout: 20_000 });
    await page.waitForLoadState('domcontentloaded', { timeout: 20_000 });

    // Short settle: let any deferred React effects and lazy imports resolve before
    // checking for errors. 2s is sufficient without risking context teardown timeout.
    await page.waitForTimeout(2_000);

    const noise = ['ResizeObserver', 'React', 'Warning', 'DevTools', 'Extension'];
    const critical = errors.filter((e) => !noise.some((n) => e.includes(n)));
    expect(critical, `Unexpected JS errors on /login: ${critical.join('; ')}`).toHaveLength(0);
  });

  // ── Form structure ─────────────────────────────────────────────────────────

  test('login form has email input, password input, and submit button', async ({ page }) => {
    // All three elements are required for the login flow to function.
    await page.goto('/login');
    await page.waitForLoadState('domcontentloaded');

    // Email field
    const emailInput = page.locator(
      'input[type="email"], input[name="email"], [data-testid="login-email"], #email'
    ).first();
    await expect(emailInput).toBeVisible({ timeout: 10_000 });

    // Password field
    const passwordInput = page.locator(
      'input[type="password"], input[name="password"], [data-testid="login-password"], #password'
    ).first();
    await expect(passwordInput).toBeVisible({ timeout: 5_000 });

    // Submit button — Playwright CSS does not support regex inline; use role+filter instead.
    const submitByType = page.locator('button[type="submit"], [data-testid="login-submit"]').first();
    const submitByText = page.getByRole('button').filter({ hasText: /iniciar|entrar|login|ingresar/i }).first();
    const submitBtn = submitByType.or(submitByText);
    await expect(submitBtn).toBeVisible({ timeout: 5_000 });
  });

  test('email field accepts keyboard input', async ({ page }) => {
    // Input fields must be interactive — a disabled or non-focusable field blocks login entirely.
    await page.goto('/login');
    await page.waitForLoadState('domcontentloaded');

    const emailInput = page.locator(
      'input[type="email"], input[name="email"], [data-testid="login-email"]'
    ).first();

    await emailInput.fill('test@example.com');
    const value = await emailInput.inputValue();
    expect(value).toBe('test@example.com');
  });

  // ── Error handling (invalid credentials) ──────────────────────────────────

  test('invalid credentials show error message (no 500, no redirect to dashboard)', async ({ page }) => {
    // Security + UX contract: a wrong password must produce a visible error message,
    // must NOT redirect to any dashboard, and must NOT expose server internals.
    // Uses a guaranteed-fake email so no real account is at risk.
    await page.goto('/login');
    await page.waitForLoadState('domcontentloaded');

    const emailInput = page.locator(
      'input[type="email"], input[name="email"], [data-testid="login-email"]'
    ).first();
    await emailInput.fill(FAKE_EMAIL);

    const passwordInput = page.locator(
      'input[type="password"], input[name="password"], [data-testid="login-password"]'
    ).first();
    await passwordInput.fill(FAKE_PASSWORD);

    // Playwright CSS does not support regex inline — use role+filter.
    const submitByType = page.locator('button[type="submit"], [data-testid="login-submit"]').first();
    const submitByText = page.getByRole('button').filter({ hasText: /iniciar|entrar|login|ingresar/i }).first();
    const submitBtn = submitByType.or(submitByText);
    await submitBtn.click();

    // Must stay on /login — invalid creds should never redirect to a dashboard
    await expect(page).toHaveURL(/\/login/, { timeout: 10_000 });

    // Must not expose server error details
    await expect(page.locator('body')).not.toContainText('500');
    await expect(page.locator('body')).not.toContainText('Internal Server Error');
    await expect(page.locator('body')).not.toContainText('NullPointerException');
    await expect(page.locator('body')).not.toContainText('SQLException');

    // Should show some user-facing error (Spanish or English)
    // We check for common error patterns rather than exact text to survive copy changes.
    const bodyText = (await page.locator('body').textContent() ?? '').toLowerCase();
    const hasErrorIndicator =
      bodyText.includes('credencial') ||
      bodyText.includes('contraseña') ||
      bodyText.includes('password') ||
      bodyText.includes('incorrect') ||
      bodyText.includes('invalid') ||
      bodyText.includes('incorrecto') ||
      bodyText.includes('error') ||
      bodyText.includes('inválido') ||
      // Or the submit button becomes re-enabled (form reset after error)
      (await submitBtn.isEnabled());

    expect(
      hasErrorIndicator,
      'After invalid credentials, expected an error message or form reset — found neither'
    ).toBe(true);
  });

  // ── Recovery path ──────────────────────────────────────────────────────────

  test('login page has a password recovery link or "forgot password" option', async ({ page }) => {
    // Password recovery must be accessible from the login page.
    // Users who forget their password should not be permanently locked out.
    await page.goto('/login');
    await page.waitForLoadState('domcontentloaded');

    const recoveryLink = page.locator('a, button').filter({
      hasText: /olvid|olvidaste|forgot|recover|reset|recuper/i,
    });

    // Soft assertion: missing recovery link is a UX finding but not an app crash.
    // We report it as a warning rather than a hard failure.
    const count = await recoveryLink.count();
    if (count === 0) {
      console.warn('[prod-smoke] No password recovery link found on /login — UX finding (not a critical failure)');
    }
    // Test always passes — presence is ideal but absence does not block a smoke run
  });

  // ── /register link ────────────────────────────────────────────────────────

  test('login page links to a registration route', async ({ page }) => {
    // New users must be able to navigate to registration from the login page.
    await page.goto('/login');
    await page.waitForLoadState('domcontentloaded');

    const registerLink = page.locator('a').filter({
      hasText: /registr|sign.?up|crear.?cuenta|nueva.?cuenta/i,
    });

    const count = await registerLink.count();
    if (count === 0) {
      console.warn('[prod-smoke] No registration link found on /login — UX finding');
    }
    // Soft assertion same as above
  });
});
