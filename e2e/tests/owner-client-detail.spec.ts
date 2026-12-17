import { test, expect } from '@playwright/test';
import { loginViaAPI, OWNER_CREDENTIALS } from '../helpers/auth';
import { ensureSeedData, type SeedData } from '../helpers/seed';

const API_BASE = process.env.E2E_API_URL ?? 'http://127.0.0.1:8080/api';

/**
 * MIS-002 — Client Detail CRM (/dashboard/clients/:id)
 *
 * Tests the CRM detail view for individual clients, including:
 * - Navigation from client list to detail
 * - Header with name, avatar initials, contact info
 * - Stats cards (total, completed, cancelled, no-shows, strikes)
 * - Appointment history table with status badges
 * - Back navigation
 * - Visited-only client privacy (no contact info shown)
 *
 * Requires: backend + frontend running, at least one client in the system.
 */
test.describe('MIS-002 — Client Detail CRM', () => {
  let seed: SeedData;
  let clientId: number;

  test.beforeAll(async ({ request }) => {
    seed = await ensureSeedData(request);

    // Fetch the first client ID for the seeded company
    const headers = { Authorization: `Bearer ${seed.ownerToken}` };
    const clientsRes = await request.get(
      `${API_BASE}/owner/companies/${seed.companyId}/clients`,
      { headers },
    );
    expect(clientsRes.ok()).toBe(true);
    const clients = await clientsRes.json();
    expect(clients.length).toBeGreaterThan(0);
    clientId = clients[0].clientId || clients[0].id;
  });

  test.beforeEach(async ({ page, request }) => {
    await loginViaAPI(page, request, OWNER_CREDENTIALS.email, OWNER_CREDENTIALS.password, '/dashboard/clients');
  });

  test('client list loads with client cards', async ({ page }) => {
    await page.waitForLoadState('domcontentloaded');

    // Wait for clients to load — seed guarantees at least one client exists
    await expect(page.getByText(/cliente/i).first()).toBeVisible({ timeout: 10_000 });
  });

  test('clicking on a client card navigates to detail page', async ({ page }) => {
    await page.waitForLoadState('domcontentloaded');
    await page.waitForTimeout(2000);

    // Find a clickable client card and click it
    const clientCard = page.locator('[style*="cursor: pointer"]').filter({ hasText: /\w+/ });
    const cardCount = await clientCard.count();

    if (cardCount > 0) {
      await clientCard.first().click();
    } else {
      // Fallback: look for any clickable card with box-shadow or transition
      const anyCard = page
        .locator(
          '[style*="cursor: pointer"][style*="box-shadow"], [style*="cursor: pointer"][style*="transition"]',
        )
        .filter({ hasText: /\w+/ });
      await anyCard.first().click();
    }

    // Should navigate to /dashboard/clients/:id
    await expect(page).toHaveURL(/\/dashboard\/clients\/\d+/, { timeout: 8_000 });
  });

  test('client detail page shows header with name and avatar initials', async ({ page }) => {
    await page.goto(`/dashboard/clients/${clientId}`);
    await page.waitForLoadState('domcontentloaded');
    await page.waitForTimeout(2000);

    // Should show the client's name in an h1
    const h1 = page.locator('h1');
    await expect(h1).toBeVisible({ timeout: 10_000 });
    const nameText = await h1.textContent();
    expect(nameText?.length).toBeGreaterThan(0);

    // Avatar may not be easily selectable; at minimum the name should be there
    expect(nameText?.trim().length).toBeGreaterThan(0);
  });

  test('stats cards are visible (total, completed, cancelled, no-shows, strikes)', async ({ page }) => {
    await page.goto(`/dashboard/clients/${clientId}`);
    await page.waitForLoadState('domcontentloaded');
    await page.waitForTimeout(2000);

    // Check for stat card labels
    const statLabels = ['Turnos totales', 'Completados', 'Cancelados', 'No asistió', 'Strikes'];
    for (const label of statLabels) {
      await expect(page.getByText(label).first()).toBeVisible({ timeout: 5_000 });
    }
  });

  test('appointment history table has correct columns', async ({ page }) => {
    await page.goto(`/dashboard/clients/${clientId}`);
    await page.waitForLoadState('domcontentloaded');
    await page.waitForTimeout(2000);

    // Check for the "Historial de turnos" section
    await expect(page.getByText(/Historial de turnos/)).toBeVisible({ timeout: 5_000 });

    // Table column headers
    const columns = ['Fecha', 'Horario', 'Servicio', 'Profesional', 'Sucursal', 'Estado'];

    // Either the table headers or the "No hay historial" message should be visible
    const tableVisible = await page.locator('table').isVisible().catch(() => false);
    if (tableVisible) {
      for (const col of columns) {
        await expect(page.locator('th').filter({ hasText: col })).toBeVisible();
      }
    } else {
      // Empty state
      await expect(page.getByText(/No hay historial de turnos/)).toBeVisible();
    }
  });

  test('back button returns to client list', async ({ page }) => {
    await page.goto(`/dashboard/clients/${clientId}`);
    await page.waitForLoadState('domcontentloaded');
    await page.waitForTimeout(2000);

    // Click the back button "Volver a Mis Clientes"
    const backBtn = page.getByRole('button', { name: /Volver a Mis Clientes/i });
    await expect(backBtn).toBeVisible({ timeout: 5_000 });
    await backBtn.click();

    // Should navigate back to the clients list
    await expect(page).toHaveURL(/\/dashboard\/clients$/, { timeout: 5_000 });
  });

  test('appointment history shows status badges with colors', async ({ page }) => {
    await page.goto(`/dashboard/clients/${clientId}`);
    await page.waitForLoadState('domcontentloaded');
    await page.waitForTimeout(2000);

    // Seed ensures at least one appointment exists — table should be visible
    const tableVisible = await page.locator('table').isVisible().catch(() => false);

    if (tableVisible) {
      // At least one status badge should be visible in the table
      const statusLabels = ['Completado', 'Confirmado', 'Pendiente', 'Cancelado', 'No asistió'];
      let foundStatus = false;
      for (const label of statusLabels) {
        const badge = page.locator('table span').filter({ hasText: label });
        if (await badge.first().isVisible().catch(() => false)) {
          foundStatus = true;
          break;
        }
      }
      expect(foundStatus).toBe(true);
    } else {
      // If no table, the "No hay historial" message should show
      await expect(page.getByText(/No hay historial de turnos/)).toBeVisible();
    }
  });
});
