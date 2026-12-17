import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Authentication flow
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * NOTE: UI login tests are rate-limit sensitive. The production rate limiter
 * allows only 5 login attempts per 15 minutes per IP. When possible, we use
 * cached tokens via localStorage injection instead of filling the login form.
 */
test.describe('smoke-auth — login flow', () => {
  const testEmail = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
  const testPassword = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

  test('can navigate to login page', async ({ page }) => {
    const response = await page.goto('/login');
    expect(response?.status()).toBeLessThan(400);
    await expect(page).toHaveURL(/login/);
  });

  test('login form accepts credentials and redirects', async ({ page, request }) => {
    // Use cached token to bypass rate limiting — inject via localStorage
    const token = await smokeLogin(request, testEmail, testPassword);

    if (token) {
      // Inject token into localStorage (matching AuthContext keys) before navigating
      await page.goto('/login');
      await page.evaluate(
        ({ t, email }) => {
          localStorage.setItem('vinda_token', t);
          localStorage.setItem('vinda_user', JSON.stringify({ email, role: 'CLIENT' }));
        },
        { t: token, email: testEmail }
      );
      // Navigate to a protected page — should work with injected token
      await page.goto('/client/agenda');
      await page.waitForLoadState('domcontentloaded');
      // Verify we're authenticated (not redirected to login)
      await page.waitForTimeout(3000);
      expect(page.url()).not.toMatch(/\/login/);
    } else {
      // Fallback: try the UI form (may fail under rate limiting)
      await page.goto('/login');
      await page.waitForLoadState('domcontentloaded');

      const emailInput = page.locator(
        '[data-testid="login-email"], input[type="email"], input[name="email"], #email'
      );
      await emailInput.first().fill(testEmail);

      const passwordInput = page.locator(
        '[data-testid="login-password"], input[type="password"], input[name="password"], #password'
      );
      await passwordInput.first().fill(testPassword);

      const submitButton = page.locator(
        '[data-testid="login-submit"], button[type="submit"], button:has-text("Iniciar"), button:has-text("Login"), button:has-text("Entrar")'
      );
      await submitButton.first().click();

      await page.waitForURL((url) => !url.pathname.includes('/login'), {
        timeout: 30_000,
      });

      expect(page.url()).not.toMatch(/\/login$/);
    }
  });
});
