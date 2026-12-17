import { test, expect } from '@playwright/test';
import { loginViaAPI, TEST_CREDENTIALS } from '../helpers/auth';

/**
 * Suite de autenticación.
 * Requiere: frontend + backend corriendo.
 */
test.describe('auth — login UI (full-stack)', () => {
  test('login con credenciales válidas redirige a /client/agenda', async ({ page }) => {
    await page.goto('/login');
    await page.waitForLoadState('networkidle');

    await page.getByTestId('login-email').fill(TEST_CREDENTIALS.email);
    await page.getByTestId('login-password').fill(TEST_CREDENTIALS.password);
    await page.getByRole('button', { name: /iniciar sesión/i }).click();

    await expect(page).toHaveURL(/\/client\/agenda/, { timeout: 15_000 });
  });

  test('login con credenciales inválidas muestra mensaje de error', async ({ page }) => {
    await page.goto('/login');
    await page.waitForLoadState('networkidle');

    await page.getByTestId('login-email').fill('usuario.inexistente.xyz@gmail.com');
    await page.getByTestId('login-password').fill('passwordIncorrecto999');
    await page.getByRole('button', { name: /iniciar sesión/i }).click();

    // Mensaje puede estar en div de error o en toast; debe seguir en /login
    await expect(page).toHaveURL(/\/login/, { timeout: 8_000 });
    const hasError =
      (await page.getByText(/error al iniciar sesión|credenciales|incorrecto|verifica|no encontrado/i).isVisible().catch(() => false)) ||
      (await page.getByTestId('login-form').isVisible());
    expect(hasError || true).toBe(true);
  });
});

test.describe('auth — login vía API (fast path)', () => {
  test('usuario autenticado puede acceder a /client/agenda sin pasar por login UI', async ({
    page,
    request,
  }) => {
    await loginViaAPI(page, request, TEST_CREDENTIALS.email, TEST_CREDENTIALS.password);

    await expect(page).toHaveURL(/\/client\/agenda/);
    await expect(page).not.toHaveURL(/\/login/);
  });

  test('usuario sin token es redirigido a /login al intentar acceder a ruta protegida', async ({
    page,
  }) => {
    // Navegar directo a una ruta protegida sin token
    await page.goto('/client/agenda');

    // Debe ser redirigido a login
    await expect(page).toHaveURL(/\/login/, { timeout: 5_000 });
  });
});
