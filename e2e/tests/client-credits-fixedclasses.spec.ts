import { test, expect } from '@playwright/test';
import { loginViaAPI, TEST_CREDENTIALS } from '../helpers/auth';

/**
 * Verifica que las páginas de Mis créditos y Mis clases fijas del cliente carguen
 * sin redirigir a login y muestren el contenido esperado.
 * Requiere backend y frontend corriendo (o E2E_BASE_URL + E2E_API_URL).
 */
test.describe('client — Mis créditos y Mis clases fijas', () => {
  test.beforeEach(async ({ page, request }) => {
    await loginViaAPI(page, request, TEST_CREDENTIALS.email, TEST_CREDENTIALS.password, null);
  });

  test('página Mis créditos carga', async ({ page }) => {
    await page.goto('/client/credits');
    await expect(page).toHaveURL(/\/client\/credits/, { timeout: 15_000 });
    await expect(page).not.toHaveURL(/\/login/);

    await expect(page.getByRole('heading', { name: /mis créditos/i })).toBeVisible({ timeout: 10_000 });
    const hasContent = page.getByText(/paquetes de créditos|aún no tenés paquetes|comprar paquetes/i).first();
    await expect(hasContent).toBeVisible({ timeout: 5_000 });
  });

  test('página Mis clases fijas carga', async ({ page }) => {
    await page.goto('/client/fixed-classes');
    await expect(page).toHaveURL(/\/client\/fixed-classes/, { timeout: 15_000 });
    await expect(page).not.toHaveURL(/\/login/);

    await expect(page.getByRole('heading', { name: /mis clases fijas/i })).toBeVisible({ timeout: 10_000 });
    const hasSection = page.getByRole('heading', { name: /mis inscripciones|inscribirse a una clase/i }).first();
    await expect(hasSection).toBeVisible({ timeout: 5_000 });
  });

  test('página Planes de una empresa carga', async ({ page }) => {
    await page.goto('/companies/1/planes');
    await expect(page).toHaveURL(/\/companies\/1\/planes/, { timeout: 15_000 });
    await expect(page).not.toHaveURL(/\/login/);

    const hasPlansContent = page.getByText(/planes|paquetes|créditos|no hay planes|empresa no encontrada/i).first();
    await expect(hasPlansContent).toBeVisible({ timeout: 8_000 });
  });

  test('Mis créditos tiene estructura esperada', async ({ page }) => {
    await page.goto('/client/credits');
    await expect(page).toHaveURL(/\/client\/credits/);
    await expect(page.getByTestId('page-mis-creditos')).toBeVisible({ timeout: 10_000 });
    await expect(page.getByRole('heading', { name: /mis créditos/i })).toBeVisible();
  });

  test('Mis clases fijas tiene secciones', async ({ page }) => {
    await page.goto('/client/fixed-classes');
    await expect(page).toHaveURL(/\/client\/fixed-classes/);
    await expect(page.getByTestId('page-mis-clases-fijas')).toBeVisible({ timeout: 10_000 });
    await expect(page.getByRole('heading', { name: /inscribirse a una clase fija/i })).toBeVisible({ timeout: 5_000 });
  });
});
