import { test, expect } from '@playwright/test';
import { loginViaAPI, OWNER_CREDENTIALS } from '../helpers/auth';

/**
 * POST-05 — Reserva presencial (walk-in).
 * Requiere: backend + frontend; usuario OWNER (owner@gmail.com / Coco1010 o E2E_OWNER_*).
 */
test.describe('walk-in — Clientes presenciales', () => {
  test.beforeEach(async ({ page, request }) => {
    await loginViaAPI(page, request, OWNER_CREDENTIALS.email, OWNER_CREDENTIALS.password, null);
  });

  test('página Clientes presenciales carga sin redirigir a login', async ({ page }) => {
    await page.goto('/owner/walk-in-clients');
    await expect(page).toHaveURL(/\/owner\/walk-in-clients/, { timeout: 15_000 });
    await expect(page).not.toHaveURL(/\/login/);

    await expect(
      page.getByRole('heading', { name: /clientes presenciales/i })
    ).toBeVisible({ timeout: 10_000 });
  });

  test('hay input de búsqueda en clientes presenciales', async ({ page }) => {
    await page.goto('/owner/walk-in-clients');
    await expect(page).toHaveURL(/\/owner\/walk-in-clients/);

    const search = page.getByPlaceholder(/buscar por nombre|teléfono|email/i);
    await expect(search).toBeVisible({ timeout: 8_000 });
  });

  test('menú configuración incluye link Clientes presenciales', async ({ page }) => {
    await page.goto('/dashboard/clients');
    await expect(page).not.toHaveURL(/\/login/);

    const configBtn = page.getByRole('button', { name: /configuración|⚙️/i }).first();
    await configBtn.click();

    await expect(page.getByText(/clientes presenciales/i).first()).toBeVisible({ timeout: 5_000 });
  });

  test('click en Clientes presenciales del menú navega a la página', async ({ page }) => {
    await page.goto('/dashboard/clients');
    const configBtn = page.getByRole('button', { name: /configuración|⚙️/i }).first();
    await configBtn.click();

    const link = page.getByText(/clientes presenciales/i).first();
    await link.click();

    await expect(page).toHaveURL(/\/owner\/walk-in-clients/, { timeout: 8_000 });
  });
});

test.describe('walk-in — API (smoke)', () => {
  test('owner puede listar clientes walk-in vía API', async ({ request }) => {
    const API_BASE = process.env.E2E_API_URL ?? 'http://localhost:8080/api';
    const loginRes = await request.post(`${API_BASE}/auth/login`, {
      data: { email: OWNER_CREDENTIALS.email, password: OWNER_CREDENTIALS.password },
    });
    expect(loginRes.ok()).toBe(true);
    const { token } = await loginRes.json();

    const listRes = await request.get(`${API_BASE}/owner/walk-in/clients`, {
      headers: { Authorization: `Bearer ${token}` },
    });
    expect(listRes.ok()).toBe(true);
    const body = await listRes.json();
    expect(Array.isArray(body) || (body && typeof body === 'object')).toBe(true);
  });
});
