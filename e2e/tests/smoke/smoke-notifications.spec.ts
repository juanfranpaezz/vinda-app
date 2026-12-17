import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Notifications security and structure
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Converted from: notifications.spec.ts (read-only sections only)
 * Excluded: PATCH /notifications/{id}/read (mutates state),
 *           PATCH /notifications/mark-all-read (mutates state)
 *
 * What this verifies:
 *   - Notifications endpoint requires authentication (401 without token)
 *   - Unread count endpoint requires authentication
 *   - PATCH mark-as-read requires authentication (security guard present)
 */
test.describe('smoke-notifications — auth guards on notification endpoints', () => {

  test('GET /notifications without auth returns 401 (not 500)', async ({ request }) => {
    // Notification list must be protected — no data leak to unauthenticated callers
    const res = await request.get('/api/notifications', { timeout: 10_000 });
    const status = res.status();
    // Must return 401, not 500 (server error) or 200 (data leak)
    expect(status).toBe(401);
  });

  test('GET /notifications/unread-count without auth returns 401', async ({ request }) => {
    // Unread count must also be protected — reveals user activity level
    const res = await request.get('/api/notifications/unread-count', { timeout: 10_000 });
    expect(res.status()).toBe(401);
  });

  test('PATCH /notifications/mark-all-read without auth returns 401', async ({ request }) => {
    // Write operation guard: mark-all-read must require auth
    const res = await request.patch('/api/notifications/mark-all-read', { timeout: 10_000 });
    expect(res.status()).toBe(401);
  });

  test('notification bell visible on /client/agenda after login', async ({ page, request }) => {
    const testEmail = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
    const testPassword = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

    // Use cached token injection to bypass rate limiting
    const token = await smokeLogin(request, testEmail, testPassword);

    await page.goto('/login', { timeout: 30_000 });

    if (token) {
      await page.evaluate(
        ({ t, email }) => {
          localStorage.setItem('vinda_token', t);
          localStorage.setItem('vinda_user', JSON.stringify({ email, role: 'CLIENT' }));
        },
        { t: token, email: testEmail }
      );
    } else {
      // Fallback: try UI form
      await page.waitForLoadState('domcontentloaded');
      const emailInput = page.locator('input[type="email"], [data-testid="login-email"]').first();
      await emailInput.fill(testEmail);
      const passwordInput = page.locator('input[type="password"], [data-testid="login-password"]').first();
      await passwordInput.fill(testPassword);
      const submitBtn = page.locator('button[type="submit"], button:has-text("Iniciar"), [data-testid="login-submit"]').first();
      await submitBtn.click();
      await page.waitForURL((url) => !url.pathname.includes('/login'), { timeout: 30_000 });
    }

    // Navigate to client agenda
    await page.goto('/client/agenda', { timeout: 30_000 });
    await page.waitForLoadState('domcontentloaded');

    // Notification bell should be in the navbar
    const bell = page.locator('[data-testid="notification-bell"]')
      .or(page.getByRole('button', { name: /notificacion/i }))
      .or(page.locator('[aria-label*="notificacion" i]'));

    await expect(bell.first()).toBeVisible({ timeout: 10_000 });
  });
});
