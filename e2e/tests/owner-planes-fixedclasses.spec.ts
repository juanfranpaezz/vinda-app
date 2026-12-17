import { test, expect } from '@playwright/test';
import { loginViaAPI, OWNER_CREDENTIALS } from '../helpers/auth';

/**
 * Verifica que las páginas de Planes/Paquetes y Clases fijas del owner carguen
 * sin redirigir a login y muestren el contenido esperado.
 * Requiere: backend y frontend corriendo; usuario OWNER en la DB (por defecto owner@gmail.com / Coco1010, o E2E_OWNER_EMAIL / E2E_OWNER_PASSWORD).
 */
test.describe('owner — Planes y Clases fijas', () => {
  test.beforeEach(async ({ page, request }) => {
    await loginViaAPI(page, request, OWNER_CREDENTIALS.email, OWNER_CREDENTIALS.password, null);
  });

  test('página Planes / Paquetes carga y muestra secciones', async ({ page }) => {
    await page.goto('/owner/planes');
    await expect(page).toHaveURL(/\/owner\/planes/, { timeout: 15_000 });
    await expect(page).not.toHaveURL(/\/login/);

    await expect(page.getByRole('heading', { name: /planes|paquetes de créditos/i })).toBeVisible({ timeout: 10_000 });
    await expect(page.getByRole('heading', { name: /paquetes activos|paquetes comprados por clientes/i }).first()).toBeVisible({ timeout: 5_000 });
  });

  test('página Clases fijas carga', async ({ page }) => {
    await page.goto('/owner/fixed-classes');
    await expect(page).toHaveURL(/\/owner\/fixed-classes/, { timeout: 15_000 });
    await expect(page).not.toHaveURL(/\/login/);

    await expect(page.getByRole('heading', { name: /clases fijas/i })).toBeVisible({ timeout: 10_000 });
  });

  test('owner puede abrir modal Nuevo paquete', async ({ page }) => {
    await page.goto('/owner/planes');
    await expect(page).toHaveURL(/\/owner\/planes/);
    await expect(page.getByTestId('planes-management')).toBeVisible({ timeout: 10_000 });
    await page.getByTestId('btn-new-package').click();
    await expect(page.locator('[data-testid="modal-new-package"]')).toBeVisible({ timeout: 10_000 });
  });
});
