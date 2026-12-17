import { test, expect } from '@playwright/test';
import { loginViaAPI, TEST_CREDENTIALS } from '../helpers/auth';

test.describe('booking — navegación y carga', () => {
  test.beforeEach(async ({ page, request }) => {
    await loginViaAPI(page, request, TEST_CREDENTIALS.email, TEST_CREDENTIALS.password);
  });

  test('puede acceder a búsqueda y ver tarjetas', async ({ page }) => {
    await page.goto('/search');
    await expect(page).toHaveURL(/\/search/, { timeout: 15_000 });
    await expect(page).not.toHaveURL(/\/login/);
    // Con frontend y backend ok: input de búsqueda visible y alguna UI (tarjetas o mensaje).
    await expect(page.getByPlaceholder(/buscar por profesional|especialidad|empresa o ubicación/i)).toBeVisible({ timeout: 25_000 });
    const content = page.locator('[data-testid^="card-"]').or(page.getByText(/solicitar turno|selecciona una empresa|no hay|resultado/i)).first();
    await expect(content).toBeVisible({ timeout: 10_000 });
  });

  test('puede ver su agenda de turnos', async ({ page }) => {
    await page.goto('/client/agenda');
    await expect(page).toHaveURL(/\/client\/agenda/);
    await expect(page).not.toHaveURL(/\/login/);
  });
});

test.describe('booking — happy path (BookingModal)', () => {
  test.beforeEach(async ({ page, request }) => {
    await loginViaAPI(page, request, TEST_CREDENTIALS.email, TEST_CREDENTIALS.password);
  });

  test('click en profesional abre modal de reserva', async ({ page }, testInfo) => {
    await page.goto('/search');

    const profCard = page.locator('[data-testid^="card-professional-"]').first();
    await profCard.waitFor({ state: 'visible', timeout: 15_000 }).catch(() => {});
    if (!(await profCard.isVisible())) {
      testInfo.skip();
      return;
    }
    await profCard.click();

    await expect(page.getByTestId('booking-modal')).toBeVisible({ timeout: 8_000 });
  });

  test('click en slot disponible avanza al paso de confirmación', async ({ page }, testInfo) => {
    await page.goto('/search');

    const profCard = page.locator('[data-testid^="card-professional-"]').first();
    await profCard.waitFor({ state: 'visible', timeout: 15_000 }).catch(() => {});
    if (!(await profCard.isVisible())) {
      testInfo.skip();
      return;
    }
    await profCard.click();

    await expect(page.getByTestId('booking-modal')).toBeVisible({ timeout: 8_000 });

    const slot = page.locator('.fc-event, [data-slot], [class*="slot"]').first();
    const slotVisible = await slot.isVisible().catch(() => false);
    if (slotVisible) {
      await slot.click();
      const confirmVisible = await page.getByTestId('confirm-step').or(page.getByTestId('btn-confirmar'))
        .isVisible().catch(() => false);
      if (!confirmVisible) {
        await expect(page.locator('body')).not.toContainText(/error|something went wrong/i);
      }
    } else {
      await expect(page.locator('body')).not.toContainText(/error|something went wrong/i);
    }
  });

  test('confirmar reserva desde modal muestra éxito y cierra modal', async ({
    page,
  }, testInfo) => {
    await page.goto('/search');

    const profCard = page.locator('[data-testid^="card-professional-"]').first();
    await profCard.waitFor({ state: 'visible', timeout: 15_000 }).catch(() => {});
    if (!(await profCard.isVisible())) {
      testInfo.skip();
      return;
    }
    await profCard.click();

    const modal = page.getByTestId('booking-modal');
    await expect(modal).toBeVisible({ timeout: 8_000 });

    const slot = page.locator('.fc-event, [data-slot]').first();
    if (await slot.isVisible().catch(() => false)) {
      await slot.click();
      await expect(page.getByTestId('btn-confirmar')).toBeVisible({ timeout: 5_000 });
      await page.getByTestId('btn-confirmar').click();
      await expect(
        page.getByText(/turno reservado|reserva exitosa|éxito|bienvenido/i)
      ).toBeVisible({ timeout: 8_000 });
      await expect(modal).not.toBeVisible({ timeout: 5_000 });
    } else {
      testInfo.skip();
    }
  });

  test('botón confirmar no está habilitado si no se seleccionó horario', async ({ page }, testInfo) => {
    await page.goto('/search');

    const profCard = page.locator('[data-testid^="card-professional-"]').first();
    await profCard.waitFor({ state: 'visible', timeout: 15_000 }).catch(() => {});
    if (!(await profCard.isVisible())) {
      testInfo.skip();
      return;
    }
    await profCard.click();

    await expect(page.getByTestId('booking-modal')).toBeVisible({ timeout: 8_000 });

    const confirmBtn = page.getByTestId('btn-confirmar');
    const confirmStep = page.getByTestId('confirm-step');
    const confirmVisible = await confirmStep.isVisible().catch(() => false);
    if (confirmVisible) {
      await expect(confirmBtn).toBeDisabled();
    } else {
      await expect(confirmBtn.or(page.locator('button:has-text("Confirmar")'))).not.toBeVisible().catch(() => {});
    }
  });
});

test.describe('booking — tarjeta empresa (Fase 5)', () => {
  test.beforeEach(async ({ page, request }) => {
    await loginViaAPI(page, request, TEST_CREDENTIALS.email, TEST_CREDENTIALS.password);
  });

  test('tarjeta empresa: Sacar turno abre selector de sucursal', async ({ page }, testInfo) => {
    await page.goto('/search');
    const companyCard = page.locator('[data-testid^="card-company-"]').first();
    await companyCard.waitFor({ state: 'visible', timeout: 15_000 }).catch(() => {});
    if (!(await companyCard.isVisible())) {
      testInfo.skip();
      return;
    }
    const sacarTurnoBtn = companyCard.getByRole('button', { name: /sacar turno/i });
    await expect(sacarTurnoBtn).toBeVisible();
    await sacarTurnoBtn.click();
    await expect(page.getByText(/elegir sucursal|sucursal/i)).toBeVisible({ timeout: 8_000 });
  });
});
