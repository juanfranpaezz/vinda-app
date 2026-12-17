import { test, expect } from '@playwright/test';

/**
 * Suite de humo — solo necesita el FRONTEND corriendo (sin backend).
 * Valida que la app React carga sin crashear y las rutas públicas responden.
 */
test.describe('smoke — app carga', () => {
  test('login page renderiza formulario completo', async ({ page }) => {
    await page.goto('/login');
    await page.waitForLoadState('networkidle');

    await expect(page.getByTestId('login-form')).toBeVisible({ timeout: 10_000 });
    await expect(page.getByTestId('login-email')).toBeVisible();
    await expect(page.getByTestId('login-password')).toBeVisible();
    await expect(page.getByRole('button', { name: /iniciar sesión/i })).toBeVisible();
    await expect(page.getByText(/no tienes cuenta/i)).toBeVisible();
  });

  test('register page accesible y renderiza sin crashear', async ({ page }) => {
    await page.goto('/register');
    await expect(page).not.toHaveURL(/error/);
    await expect(page.locator('body')).not.toBeEmpty();
  });

  test('ruta desconocida no crashea la app', async ({ page }) => {
    await page.goto('/ruta-que-no-existe-xyz');
    await expect(page).not.toHaveURL(/error/);
    await expect(page.locator('body')).not.toBeEmpty();
  });

  test('no hay errores de consola críticos en /login', async ({ page }) => {
    const errors: string[] = [];
    page.on('pageerror', (err) => errors.push(err.message));

    await page.goto('/login');
    await page.waitForLoadState('networkidle');

    expect(errors).toHaveLength(0);
  });
});
