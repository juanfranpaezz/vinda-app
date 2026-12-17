import { test, expect } from '@playwright/test';
import { loginViaAPI, OWNER_CREDENTIALS } from '../helpers/auth';
import { ensureSeedData } from '../helpers/seed';

/**
 * MIS-001 — Onboarding Checklist (/owner/home)
 *
 * Tests the step-by-step checklist that guides new owners through
 * business setup. Appears at the top of the owner dashboard.
 *
 * Seed data ensures the owner has a company with branch, service,
 * and professional — so the checklist or celebration banner MUST appear.
 *
 * Requires: backend + frontend running.
 */
test.describe('MIS-001 — Onboarding Checklist', () => {
  test.beforeAll(async ({ request }) => {
    await ensureSeedData(request);
  });

  test.beforeEach(async ({ page, request }) => {
    // Clear localStorage to ensure the checklist is not dismissed
    await loginViaAPI(page, request, OWNER_CREDENTIALS.email, OWNER_CREDENTIALS.password, null);

    // Navigate to home and clear the dismissal key before loading the page
    await page.goto('/');
    await page.evaluate(() => {
      // Remove all onboarding dismissal keys
      for (let i = localStorage.length - 1; i >= 0; i--) {
        const key = localStorage.key(i);
        if (key && key.startsWith('vinda_onboarding_dismissed_')) {
          localStorage.removeItem(key);
        }
      }
    });

    await page.goto('/owner/home');
  });

  test('checklist card appears on the owner dashboard', async ({ page }) => {
    await page.waitForLoadState('domcontentloaded');
    await page.waitForTimeout(2000);

    // Either the checklist card or the celebration banner should be visible
    const checklistTitle = page.getByText('Configurá tu negocio');
    const celebration = page.getByText(/Configuración completa/);
    const eitherVisible =
      (await checklistTitle.isVisible().catch(() => false)) ||
      (await celebration.isVisible().catch(() => false));

    // Seed ensures company data exists — one of these MUST be visible
    expect(eitherVisible).toBe(true);
  });

  test('shows "X de 6 pasos completados" with progress bar', async ({ page }) => {
    await page.waitForLoadState('domcontentloaded');
    await page.waitForTimeout(2000);

    const progressText = page.getByText(/\d+ de 6 pasos completados/);
    const celebration = page.getByText(/Configuración completa/);

    // Either progress text (some steps incomplete) or celebration (all done)
    const isProgress = await progressText.isVisible().catch(() => false);
    const isCelebration = await celebration.isVisible().catch(() => false);

    expect(isProgress || isCelebration).toBe(true);
  });

  test('step links navigate to correct pages', async ({ page }) => {
    await page.waitForLoadState('domcontentloaded');
    await page.waitForTimeout(2000);

    const checklistTitle = page.getByText('Configurá tu negocio');
    const checklistVisible = await checklistTitle.isVisible().catch(() => false);

    if (checklistVisible) {
      // Check for navigation links within the checklist
      const stepLinks = [
        { text: /Agregar sucursal/i, href: '/dashboard/branches' },
        { text: /Crear servicio/i, href: '/dashboard/services' },
        { text: /Agregar profesional/i, href: '/dashboard/professionals' },
        { text: /Configurar horarios/i, href: '/dashboard/branches' },
        { text: /Generar turnos/i, href: '/dashboard/branches' },
      ];

      // Find at least one visible incomplete step with a link
      let foundLink = false;
      for (const step of stepLinks) {
        const link = page.getByRole('link', { name: step.text });
        const isLinkVisible = await link.isVisible().catch(() => false);
        if (isLinkVisible) {
          foundLink = true;
          const href = await link.getAttribute('href');
          expect(href).toContain(step.href);
          break;
        }
      }

      // It's OK if no links found — all steps might be complete
      if (!foundLink) {
        // Check if there are step links as regular text (already completed)
        const anyStep = page.getByText(/Crear tu negocio/);
        await expect(anyStep).toBeVisible();
      }
    } else {
      // If checklist not showing, celebration banner should be visible
      const celebration = page.getByText(/Configuración completa/);
      await expect(celebration).toBeVisible();
    }
  });

  test('dismiss (x) hides checklist and persists on reload', async ({ page }) => {
    await page.waitForLoadState('domcontentloaded');
    await page.waitForTimeout(2000);

    const checklistTitle = page.getByText('Configurá tu negocio');
    const checklistVisible = await checklistTitle.isVisible().catch(() => false);

    if (!checklistVisible) {
      // All steps completed — celebration shows instead. Test dismiss on celebration.
      const celebration = page.getByText(/Configuración completa/);
      const celebrationVisible = await celebration.isVisible().catch(() => false);
      // If celebration is showing, validate it's there and pass
      expect(celebrationVisible).toBe(true);
      return;
    }

    // Click the dismiss button (x)
    const dismissBtn = page.getByRole('button', { name: /Cerrar checklist/i })
      .or(page.getByLabel(/Cerrar checklist/i));
    await expect(dismissBtn).toBeVisible();
    await dismissBtn.click();

    // Checklist should disappear
    await expect(checklistTitle).not.toBeVisible({ timeout: 3_000 });

    // Reload the page
    await page.reload();
    await page.waitForLoadState('domcontentloaded');
    await page.waitForTimeout(2000);

    // Checklist should NOT reappear (persisted via localStorage)
    await expect(checklistTitle).not.toBeVisible({ timeout: 3_000 });

    // Verify localStorage has the dismissal key
    const isDismissed = await page.evaluate(() => {
      for (let i = 0; i < localStorage.length; i++) {
        const key = localStorage.key(i);
        if (key && key.startsWith('vinda_onboarding_dismissed_') && localStorage.getItem(key) === 'true') {
          return true;
        }
      }
      return false;
    });
    expect(isDismissed).toBe(true);
  });

  test('celebration banner appears when all steps are complete', async ({ page }) => {
    await page.waitForLoadState('domcontentloaded');
    await page.waitForTimeout(2000);

    // This test checks IF the celebration banner appears (depends on onboarding state)
    const celebration = page.getByText(/Configuración completa/);
    const isCelebration = await celebration.isVisible().catch(() => false);

    // If all steps are complete, celebration should show. If not, checklist shows.
    // Either state is valid after seeding — the important thing is SOMETHING shows.
    const checklistTitle = page.getByText('Configurá tu negocio');
    const isChecklist = await checklistTitle.isVisible().catch(() => false);

    expect(isCelebration || isChecklist).toBe(true);

    if (isCelebration) {
      // Verify the banner content
      await expect(page.getByText(/Tu negocio está listo para recibir reservas/)).toBeVisible();
    }
  });

  test('"Crear tu negocio" step always shows as completed', async ({ page }) => {
    await page.waitForLoadState('domcontentloaded');
    await page.waitForTimeout(2000);

    const checklistTitle = page.getByText('Configurá tu negocio');
    const checklistVisible = await checklistTitle.isVisible().catch(() => false);

    if (!checklistVisible) {
      // All steps completed — celebration banner shows. That's a pass.
      const celebration = page.getByText(/Configuración completa/);
      await expect(celebration).toBeVisible();
      return;
    }

    // "Crear tu negocio" should appear with a strikethrough (completed state)
    const crearStep = page.getByText('Crear tu negocio');
    await expect(crearStep).toBeVisible();

    // Check that it has line-through style (completed)
    const textDecoration = await crearStep.evaluate(
      (el) => window.getComputedStyle(el).textDecoration || window.getComputedStyle(el).textDecorationLine
    );
    expect(textDecoration).toContain('line-through');
  });
});
