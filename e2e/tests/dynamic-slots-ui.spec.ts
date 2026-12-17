import { test, expect } from '@playwright/test';

const API_BASE = process.env.E2E_API_URL ?? 'http://127.0.0.1:8080/api';
/** GET público: no depender de /actuator/health (puede ser 503 si un HealthIndicator falla). */
const BACKEND_READY_URL = `${API_BASE}/public/companies`;

/**
 * Tests de UI de slots dinámicos. Solo se ejecutan en proyecto chromium-owner
 * (storage state con owner ya logueado). Config: testMatch en playwright.config.
 * Requieren backend y frontend corriendo (ver README y RUNBOOK).
 */
test.describe('dynamic-slots — configuración del owner (UI)', () => {
  test.beforeAll(async ({ request }) => {
    const res = await request.get(BACKEND_READY_URL, { timeout: 10_000 }).catch(() => null);
    if (!res?.ok()) {
      throw new Error(
        `E2E UI: backend no alcanzable (${BACKEND_READY_URL}). ` +
          'Asegurá que el backend esté corriendo (p. ej. mvn spring-boot:run en backend con perfil dev).'
      );
    }
  });

  test.beforeEach(async ({ page }) => {
    await page.goto('/owner/company-settings?tab=dynamic-slots');
    await page.waitForLoadState('domcontentloaded', { timeout: 15_000 }).catch(() => {});
    const url = page.url();
    if (url.includes('/login')) {
      throw new Error(
        'E2E UI: la sesión del storage state llevó a /login. ' +
          'Asegurá que backend y frontend estén corriendo (p. ej. npm run dev en backend y frontend).'
      );
    }
    await expect(page).toHaveURL(/\/owner\//, { timeout: 20_000 });
    await page.waitForLoadState('networkidle', { timeout: 15_000 }).catch(() => {});
    await expect(page.getByRole('heading', { name: /Configuración/i })).toBeVisible({ timeout: 15_000 });
  });

  test('tab de slots dinámicos visible y muestra profesionales', async ({ page }) => {
    const tab = page.locator('button').filter({ hasText: /Slots dinámicos/i }).first();
    await expect(tab).toBeVisible({ timeout: 20_000 });
    await tab.click();
    // Panel puede mostrar "Cargando empresa…", "Cargando..." (tab), luego título o "No hay profesionales asignados"
    const anyContent = page.getByText(/Cargando empresa|Cargando\.\.\.|Slots dinámicos por profesional|No hay profesionales asignados/);
    await expect(anyContent).toBeVisible({ timeout: 15_000 });
    const heading = page.getByText(/Slots dinámicos por profesional|No hay profesionales asignados/);
    await expect(heading).toBeVisible({ timeout: 25_000 });
  });

  test('puede ver estado INACTIVO o botón activar o mensaje sin profesionales', async ({ page }) => {
    const tab = page.locator('button').filter({ hasText: /Slots dinámicos/i }).first();
    await expect(tab).toBeVisible({ timeout: 20_000 });
    await tab.click();

    const anyContent = page.getByText(/Cargando empresa|Cargando\.\.\.|Slots dinámicos por profesional|No hay profesionales asignados/);
    await expect(anyContent).toBeVisible({ timeout: 15_000 });

    const inactiveBadge = page.getByText('INACTIVO').first();
    const activateBtn = page.getByText('Activar slots dinámicos').first();
    const noProfs = page.getByText(/No hay profesionales asignados/);

    await expect(
      inactiveBadge.or(activateBtn).or(noProfs)
    ).toBeVisible({ timeout: 25_000 });
  });
});
