import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Admin panel access
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Uses API login + localStorage injection to avoid UI rate limiting.
 */
test.describe('smoke-admin — admin panel login', () => {
  const adminEmail = process.env.E2E_ADMIN_EMAIL ?? 'vindaappteam@gmail.com';
  const adminPassword = process.env.E2E_ADMIN_PASSWORD ?? 'REDACTED_DEV_ADMIN_PASSWORD';

  test('admin can login and access panel', async ({ page, request }) => {
    // Get admin token via API (uses cache to avoid rate limit)
    const adminToken = await smokeLogin(request, adminEmail, adminPassword);

    if (!adminToken) {
      // Token unavailable — try UI login as fallback
      await page.goto('/login', { timeout: 30_000 });
      await page.waitForLoadState('domcontentloaded');

      const emailInput = page.locator(
        '[data-testid="login-email"], input[type="email"], input[name="email"], #email'
      );
      await emailInput.first().fill(adminEmail);

      const passwordInput = page.locator(
        '[data-testid="login-password"], input[type="password"], input[name="password"], #password'
      );
      await passwordInput.first().fill(adminPassword);

      const submitButton = page.locator(
        '[data-testid="login-submit"], button[type="submit"], button:has-text("Iniciar"), button:has-text("Login")'
      );
      await submitButton.first().click();

      await page.waitForURL((url) => !url.pathname.includes('/login'), {
        timeout: 30_000,
      });
    } else {
      // Inject token into localStorage — faster and avoids rate limit
      await page.goto('/', { timeout: 30_000 });
      await page.evaluate(
        ({ token, email }) => {
          localStorage.setItem('vinda_token', token);
          localStorage.setItem('vinda_user', JSON.stringify({ email, role: 'ADMINISTRATOR' }));
        },
        { token: adminToken, email: adminEmail }
      );

      // Navigate to admin panel
      await page.goto('/admin', { timeout: 30_000 });
      await page.waitForLoadState('domcontentloaded');
      // Give React time to process the stored auth
      await page.waitForTimeout(2000);
    }

    // Verify admin panel loaded — look for 'admin' or 'panel' in URL or content
    const url = page.url().toLowerCase();
    const bodyText = await page.textContent('body');
    const bodyLower = bodyText?.toLowerCase() ?? '';

    const isAdminContext =
      url.includes('admin') ||
      url.includes('panel') ||
      url.includes('dashboard') ||
      bodyLower.includes('admin') ||
      bodyLower.includes('panel') ||
      bodyLower.includes('administrador') ||
      bodyLower.includes('empresas') ||
      bodyLower.includes('usuarios');

    expect(isAdminContext).toBe(true);
  });
});
