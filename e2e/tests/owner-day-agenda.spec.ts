import { test, expect } from '@playwright/test';
import { loginViaAPI, OWNER_CREDENTIALS } from '../helpers/auth';
import { ensureSeedData } from '../helpers/seed';

/**
 * MIS-003 — Owner Day Agenda (/owner/agenda)
 *
 * Tests the daily agenda view where owners see all appointments
 * grouped by professional, with date navigation and keyboard shortcuts.
 *
 * Requires: backend + frontend running.
 */
test.describe('MIS-003 — Owner Day Agenda', () => {
  test.beforeAll(async ({ request }) => {
    // Seed ensures at least one appointment exists for today
    await ensureSeedData(request);
  });

  test.beforeEach(async ({ page, request }) => {
    await loginViaAPI(page, request, OWNER_CREDENTIALS.email, OWNER_CREDENTIALS.password, '/owner/agenda');
  });

  test('page loads with today\'s date in the header', async ({ page }) => {
    // The header should display "Hoy -- " prefix when viewing today
    await expect(page.getByText(/Hoy\s*—/)).toBeVisible({ timeout: 10_000 });

    // The URL should have today's date as query param (or no date param defaulting to today)
    const url = page.url();
    const today = new Date().toISOString().split('T')[0];
    // Either no date param (defaults to today) or explicit today
    const hasCorrectDate = !url.includes('date=') || url.includes(`date=${today}`);
    expect(hasCorrectDate).toBe(true);
  });

  test('navigate to previous day with "Anterior" button', async ({ page }) => {
    await expect(page.getByText(/Hoy\s*—/)).toBeVisible({ timeout: 10_000 });

    // Click "Anterior" button
    await page.getByRole('button', { name: /Anterior/i }).click();

    // Should no longer show "Hoy" in the header
    await expect(page.getByText(/Hoy\s*—/)).not.toBeVisible({ timeout: 3_000 });

    // URL should have a date= param for yesterday
    const yesterday = new Date();
    yesterday.setDate(yesterday.getDate() - 1);
    const expectedDate = yesterday.toISOString().split('T')[0];
    await expect(page).toHaveURL(new RegExp(`date=${expectedDate}`));
  });

  test('navigate to next day with "Siguiente" button', async ({ page }) => {
    await expect(page.getByText(/Hoy\s*—/)).toBeVisible({ timeout: 10_000 });

    // First go to previous day
    await page.getByRole('button', { name: /Anterior/i }).click();
    await expect(page.getByText(/Hoy\s*—/)).not.toBeVisible({ timeout: 3_000 });

    // Then go forward (back to today)
    await page.getByRole('button', { name: /Siguiente/i }).click();
    await expect(page.getByText(/Hoy\s*—/)).toBeVisible({ timeout: 5_000 });
  });

  test('date picker changes URL to selected date', async ({ page }) => {
    await expect(page.getByText(/Hoy\s*—/)).toBeVisible({ timeout: 10_000 });

    // Find the date input and set a specific future date
    const datePicker = page.locator('input[type="date"]');
    await expect(datePicker).toBeVisible();

    const targetDate = '2026-04-15';
    await datePicker.fill(targetDate);

    // URL should update with the selected date
    await expect(page).toHaveURL(new RegExp(`date=${targetDate}`), { timeout: 5_000 });

    // Should NOT show "Hoy" prefix since it's a different date
    await expect(page.getByText(/Hoy\s*—/)).not.toBeVisible({ timeout: 3_000 });

    // Should show the date formatted (15 de abril)
    await expect(page.getByText(/15 de abril/)).toBeVisible();
  });

  test('direct URL with ?date= loads the correct date', async ({ page }) => {
    const targetDate = '2026-04-15';
    await page.goto(`/owner/agenda?date=${targetDate}`);

    // Should display April 15 in the header
    await expect(page.getByText(/15 de abril/)).toBeVisible({ timeout: 10_000 });

    // Should not show "Hoy"
    await expect(page.getByText(/Hoy\s*—/)).not.toBeVisible({ timeout: 3_000 });
  });

  test('"Volver a hoy" button appears on non-today dates and works', async ({ page }) => {
    // Navigate to a future date
    const datePicker = page.locator('input[type="date"]');
    await expect(datePicker).toBeVisible({ timeout: 10_000 });
    await datePicker.fill('2026-04-15');

    // Wait for URL to update
    await expect(page).toHaveURL(/date=2026-04-15/, { timeout: 5_000 });

    // "Volver a hoy" button should be visible
    const volverBtn = page.getByRole('button', { name: /Volver a hoy/i });
    await expect(volverBtn).toBeVisible();

    // Click it
    await volverBtn.click();

    // Should go back to today
    await expect(page.getByText(/Hoy\s*—/)).toBeVisible({ timeout: 5_000 });

    // "Volver a hoy" should disappear
    await expect(volverBtn).not.toBeVisible({ timeout: 3_000 });
  });

  test('"Volver a hoy" is NOT visible when already on today', async ({ page }) => {
    await expect(page.getByText(/Hoy\s*—/)).toBeVisible({ timeout: 10_000 });
    await expect(page.getByRole('button', { name: /Volver a hoy/i })).not.toBeVisible();
  });

  test('empty day shows "La agenda esta libre" message', async ({ page }) => {
    // Navigate to a far future date (likely no appointments)
    await page.goto('/owner/agenda?date=2026-12-25');

    // Wait for content to load — the app renders either or both messages
    // Use .first() to avoid strict-mode violation when both messages are present
    await expect(page.getByText(/No hay turnos para este día|La agenda está libre/).first()).toBeVisible({
      timeout: 10_000,
    });
  });

  test('keyboard navigation: ArrowLeft goes to previous day', async ({ page }) => {
    await expect(page.getByText(/Hoy\s*—/)).toBeVisible({ timeout: 10_000 });

    // Press ArrowLeft (make sure focus is not on an input)
    await page.locator('body').press('ArrowLeft');

    // Should navigate to yesterday
    await expect(page.getByText(/Hoy\s*—/)).not.toBeVisible({ timeout: 3_000 });

    const yesterday = new Date();
    yesterday.setDate(yesterday.getDate() - 1);
    const expectedDate = yesterday.toISOString().split('T')[0];
    await expect(page).toHaveURL(new RegExp(`date=${expectedDate}`));
  });

  test('keyboard navigation: ArrowRight goes to next day', async ({ page }) => {
    // First go to yesterday
    await page.goto('/owner/agenda');
    await expect(page.getByText(/Hoy\s*—/)).toBeVisible({ timeout: 10_000 });

    await page.locator('body').press('ArrowLeft');
    await expect(page.getByText(/Hoy\s*—/)).not.toBeVisible({ timeout: 3_000 });

    // ArrowRight should go back to today
    await page.locator('body').press('ArrowRight');
    await expect(page.getByText(/Hoy\s*—/)).toBeVisible({ timeout: 5_000 });
  });

  test('professional groups are collapsible', async ({ page }) => {
    // Seed guarantees at least one appointment for today, so groups should appear.
    await expect(page.getByText(/Hoy\s*—/)).toBeVisible({ timeout: 10_000 });

    // Wait for loading to complete
    await page.waitForTimeout(1500);

    // Check if there are professional groups (buttons with aria-expanded)
    const groupHeaders = page.locator('button[aria-expanded]');
    await expect(groupHeaders.first()).toBeVisible({ timeout: 5_000 });

    // Click the first group header to collapse it
    const firstHeader = groupHeaders.first();
    await expect(firstHeader).toHaveAttribute('aria-expanded', 'true');
    await firstHeader.click();
    await expect(firstHeader).toHaveAttribute('aria-expanded', 'false');

    // Click again to expand
    await firstHeader.click();
    await expect(firstHeader).toHaveAttribute('aria-expanded', 'true');
  });

  test('professional group shows name and appointment count', async ({ page }) => {
    await expect(page.getByText(/Hoy\s*—/)).toBeVisible({ timeout: 10_000 });
    await page.waitForTimeout(1500);

    // Seed guarantees at least one appointment for today
    const groupHeaders = page.locator('button[aria-expanded]');
    await expect(groupHeaders.first()).toBeVisible({ timeout: 5_000 });

    // Each group header should contain the professional name and "X turno(s)" text
    const firstHeader = groupHeaders.first();
    const headerText = await firstHeader.textContent();
    expect(headerText).toMatch(/\d+\s+turnos?/);
  });

  test('agenda tile on dashboard navigates to /owner/agenda', async ({ page }) => {
    await page.goto('/owner/home');
    await page.waitForLoadState('domcontentloaded');

    // Look for the "Agenda del dia" tile/link
    const agendaLink = page.getByRole('link', { name: /agenda del día|agenda/i })
      .or(page.getByText(/agenda del día/i));
    const hasLink = await agendaLink.first().isVisible().catch(() => false);

    if (!hasLink) {
      // Try finding via CalendarDays icon link
      const calendarLink = page.locator('a[href*="/owner/agenda"]');
      await expect(calendarLink.first()).toBeVisible({ timeout: 5_000 });
      await calendarLink.first().click();
    } else {
      await agendaLink.first().click();
    }

    await expect(page).toHaveURL(/\/owner\/agenda/, { timeout: 5_000 });
  });
});
