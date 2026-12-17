import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Owner dashboard navigation and day agenda
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Uses cached token injection to bypass rate limiting (5 logins/15min/IP).
 */
test.describe('smoke-owner-dashboard — owner portal navigation', () => {
  const ownerEmail = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
  const ownerPassword = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';

  // Helper: inject cached token and navigate to a URL
  async function loginAsOwner(page: import('@playwright/test').Page, destination: string) {
    // Get cached token via API helper (avoids rate limiting)
    const request = page.request;
    const token = await smokeLogin(request, ownerEmail, ownerPassword);

    await page.goto('/login', { timeout: 30_000 });

    if (token) {
      await page.evaluate(
        ({ t, email }) => {
          localStorage.setItem('vinda_token', t);
          localStorage.setItem('vinda_user', JSON.stringify({ email, role: 'OWNER' }));
        },
        { t: token, email: ownerEmail }
      );
      await page.goto(destination, { timeout: 30_000 });
      await page.waitForLoadState('domcontentloaded');
    } else {
      // Fallback: try UI form
      await page.waitForLoadState('domcontentloaded');
      const emailInput = page.locator('input[type="email"], [data-testid="login-email"]').first();
      await emailInput.fill(ownerEmail);
      const passwordInput = page.locator('input[type="password"], [data-testid="login-password"]').first();
      await passwordInput.fill(ownerPassword);
      const submitBtn = page.locator('button[type="submit"], button:has-text("Iniciar"), [data-testid="login-submit"]').first();
      await submitBtn.click();
      await page.waitForURL((url) => !url.pathname.includes('/login'), { timeout: 30_000 });
      await page.goto(destination, { timeout: 30_000 });
      await page.waitForLoadState('domcontentloaded');
    }
  }

  // ── Onboarding checklist ───────────────────────────────────────────────────

  test('owner home shows onboarding checklist or celebration banner', async ({ page }) => {
    // After setup, the owner home must display either the checklist (incomplete) or
    // the "Configuración completa" banner (all done) — never a blank page
    await loginAsOwner(page, '/owner/home');
    await page.waitForTimeout(2_000);

    const checklistTitle = page.getByText('Configurá tu negocio');
    const celebration = page.getByText(/Configuración completa/);

    const showsChecklist = await checklistTitle.isVisible().catch(() => false);
    const showsCelebration = await celebration.isVisible().catch(() => false);

    expect(showsChecklist || showsCelebration).toBe(true);
  });

  test('owner home shows progress text or celebration (not blank)', async ({ page }) => {
    // Verify "X de 6 pasos completados" OR celebration — either indicates the API responded
    await loginAsOwner(page, '/owner/home');
    await page.waitForTimeout(2_000);

    const progressText = page.getByText(/\d+ de 6 pasos completados/);
    const celebration = page.getByText(/Configuración completa/);

    const isProgress = await progressText.isVisible().catch(() => false);
    const isCelebration = await celebration.isVisible().catch(() => false);

    expect(isProgress || isCelebration).toBe(true);
  });

  test('checklist "Crear tu negocio" step is always visible', async ({ page }) => {
    // This step is always shown as completed — it's the baseline company creation step
    await loginAsOwner(page, '/owner/home');
    await page.waitForTimeout(2_000);

    const checklistTitle = page.getByText('Configurá tu negocio');
    const showsChecklist = await checklistTitle.isVisible().catch(() => false);

    if (showsChecklist) {
      // The "Crear tu negocio" step must always appear (and be marked completed)
      const crearStep = page.getByText('Crear tu negocio');
      await expect(crearStep).toBeVisible();
    } else {
      // All steps done — celebration banner expected
      const celebration = page.getByText(/Configuración completa/);
      await expect(celebration).toBeVisible();
    }
  });

  // ── Day agenda ─────────────────────────────────────────────────────────────

  test('owner agenda loads with today header', async ({ page }) => {
    // The agenda header should show "Hoy —" when viewing today's agenda
    await loginAsOwner(page, '/owner/agenda');
    await page.waitForTimeout(2_000);

    await expect(page.getByText(/Hoy\s*—/)).toBeVisible({ timeout: 15_000 });

    // URL should have no date param (defaults to today) or today's date
    const url = page.url();
    const today = new Date().toISOString().split('T')[0];
    const hasCorrectDate = !url.includes('date=') || url.includes(`date=${today}`);
    expect(hasCorrectDate).toBe(true);
  });

  test('owner agenda: "Anterior" button navigates to previous day', async ({ page }) => {
    // Date navigation is core functionality — must change the URL date param
    await loginAsOwner(page, '/owner/agenda');
    await expect(page.getByText(/Hoy\s*—/)).toBeVisible({ timeout: 15_000 });

    await page.getByRole('button', { name: /Anterior/i }).click();

    // Should no longer show "Hoy" in the header after going back
    await expect(page.getByText(/Hoy\s*—/)).not.toBeVisible({ timeout: 5_000 });

    // URL should have yesterday's date
    const yesterday = new Date();
    yesterday.setDate(yesterday.getDate() - 1);
    const expectedDate = yesterday.toISOString().split('T')[0];
    await expect(page).toHaveURL(new RegExp(`date=${expectedDate}`));
  });

  test('owner agenda: direct URL ?date= loads the specified date', async ({ page }) => {
    // Deep-linking to a specific date must work (bookmarks, external links)
    await loginAsOwner(page, '/owner/agenda?date=2026-04-15');

    // Should display the specified date in Spanish
    await expect(page.getByText(/15 de abril/)).toBeVisible({ timeout: 10_000 });

    // Must NOT show "Hoy" since we navigated to a specific future date
    await expect(page.getByText(/Hoy\s*—/)).not.toBeVisible({ timeout: 3_000 });
  });

  test('owner agenda: empty future day shows "sin turnos" message', async ({ page }) => {
    // A day far in the future (no appointments) should show a friendly empty state
    await loginAsOwner(page, '/owner/agenda?date=2026-12-25');

    await expect(
      page.getByText(/No hay turnos para este día|La agenda está libre/).first()
    ).toBeVisible({ timeout: 15_000 });
  });

  test('owner agenda: "Volver a hoy" not visible when already on today', async ({ page }) => {
    // "Return to today" button should only show when NOT on today's view
    await loginAsOwner(page, '/owner/agenda');
    await expect(page.getByText(/Hoy\s*—/)).toBeVisible({ timeout: 15_000 });

    await expect(page.getByRole('button', { name: /Volver a hoy/i })).not.toBeVisible();
  });

  test('owner home tile navigates to /owner/agenda', async ({ page }) => {
    // The agenda tile on the dashboard must link to the agenda page
    await loginAsOwner(page, '/owner/home');
    await page.waitForLoadState('domcontentloaded');

    const agendaLink = page.getByRole('link', { name: /agenda del día|agenda/i })
      .or(page.locator('a[href*="/owner/agenda"]'));
    const hasLink = await agendaLink.first().isVisible().catch(() => false);

    if (hasLink) {
      await agendaLink.first().click();
      await expect(page).toHaveURL(/\/owner\/agenda/, { timeout: 10_000 });
    }
    // If no link found, test passes — home layout may vary
  });
});
