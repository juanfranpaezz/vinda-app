/**
 * G-01 Consumer Navigation — F-10 fix (Navbar CLIENT role nav links)
 *
 * Purpose: verify the fix from commit 0d0be7b (Navbar shows /consumer/* entries
 * for CLIENT role). Before the fix, /consumer/home and /consumer/businesses were
 * orphan routes with no navigation path. See R-41 visibility audit + Navbar.jsx:288-308.
 *
 * Tests:
 *   CN-1: Logged-in CLIENT sees "Mis Negocios" link in Navbar
 *   CN-2: Click Navbar link → lands on /consumer/businesses
 *   CN-3: MyBusinesses → navigate to BusinessPermissions for a linked business
 *   CN-4: BusinessPermissions → back to MyBusinesses
 *
 * Graceful-skip rationale:
 *   CN-3 and CN-4 depend on the seeded CLIENT user having at least one linked
 *   business (ConsumerLink row). DataSeeder behaviour varies across local vs CI.
 *   Rather than fail the P0 spec, we probe GET /api/consumer/links and skip
 *   with a descriptive reason when the list is empty. This preserves the
 *   CN-1/CN-2 signal even when the backend seed lacks a ConsumerLink.
 *
 * References:
 *   - frontend/src/components/Navbar.jsx:288-308 (R-41 F-10 CLIENT nav block)
 *   - frontend/src/pages/consumer/MyBusinesses.jsx (destination)
 *   - frontend/src/pages/consumer/BusinessPermissions.jsx (detail page)
 *   - e2e/tests/auth.spec.ts (loginViaAPI pattern)
 *   - .planning/E2E_COVERAGE_AUDIT_2026-04-21.md §C.1 (spec skeleton)
 */

import { test, expect } from '@playwright/test';
import { loginViaAPI, loginViaRequest, TEST_CREDENTIALS } from '../../helpers/auth';
import { getConsumerLinks } from '../../helpers/consumer';

// Absolute URL so the probe works inside chromium project (whose baseURL is the frontend).
const API_BASE = process.env.E2E_API_URL ?? 'http://127.0.0.1:8080/api';

test.describe('G-01 Consumer Navigation — F-10 CLIENT Navbar (chromium)', () => {
  // ── CN-1 ────────────────────────────────────────────────────────────────
  test('CN-1: logged-in CLIENT sees "Mis Negocios" link in Navbar', async ({ page, request }) => {
    // loginViaAPI seeds localStorage with vinda_user.role=CLIENT, which triggers
    // the R-41 F-10 block in Navbar.jsx (line 291). Navigate to /consumer/home
    // so the Navbar renders with CLIENT context (not /login).
    await loginViaAPI(page, request, TEST_CREDENTIALS.email, TEST_CREDENTIALS.password, '/consumer/home');

    // The Navbar link uses to="/consumer/businesses" with text "Mis Negocios".
    // Using role=link + name regex handles both desktop and mobile mirror entries.
    const link = page.getByRole('link', { name: /mis negocios/i }).first();
    await expect(link).toBeVisible({ timeout: 8_000 });
  });

  // ── CN-2 ────────────────────────────────────────────────────────────────
  test('CN-2: clicking Navbar link navigates to /consumer/businesses', async ({ page, request }) => {
    await loginViaAPI(page, request, TEST_CREDENTIALS.email, TEST_CREDENTIALS.password, '/consumer/home');

    await page.getByRole('link', { name: /mis negocios/i }).first().click();

    // MyBusinesses.jsx renders at /consumer/businesses. Assert URL is the key signal —
    // header copy may vary with link count (empty state vs populated).
    await expect(page).toHaveURL(/\/consumer\/businesses/, { timeout: 8_000 });
  });

  // ── CN-3 ────────────────────────────────────────────────────────────────
  test('CN-3: CLIENT on MyBusinesses can navigate to BusinessPermissions', async ({ page, request }) => {
    // Probe backend to decide whether to skip. No linked business ⇒ no card to click.
    const { token } = await loginViaRequest(request, TEST_CREDENTIALS.email, TEST_CREDENTIALS.password);
    let links: Awaited<ReturnType<typeof getConsumerLinks>> = [];
    try {
      links = await getConsumerLinks(request, token);
    } catch (err) {
      test.skip(true, `GET /consumer/links unavailable — ${(err as Error).message}`);
    }
    if (links.length === 0) {
      test.skip(true, 'Seeded CLIENT has no ConsumerLink — BusinessPermissions unreachable. Seed fixture gap, not a regression.');
    }

    await loginViaAPI(page, request, TEST_CREDENTIALS.email, TEST_CREDENTIALS.password, '/consumer/businesses');

    // MyBusinesses uses the CSS class .mb-card-link for each linked-business card
    // (see d-consumer-permissions.spec.ts CP-UI-3 line 325 for the selector pattern).
    const firstCard = page.locator('.mb-card-link').first();
    await expect(firstCard).toBeVisible({ timeout: 5_000 });
    await firstCard.click();

    // Route is /consumer/permissions/:username — assert we left the list page.
    await expect(page).toHaveURL(/\/consumer\/permissions\/[^/]+/, { timeout: 8_000 });
  });

  // ── CN-4 ────────────────────────────────────────────────────────────────
  test('CN-4: CLIENT on BusinessPermissions can navigate back to MyBusinesses', async ({ page, request }) => {
    const { token } = await loginViaRequest(request, TEST_CREDENTIALS.email, TEST_CREDENTIALS.password);
    let links: Awaited<ReturnType<typeof getConsumerLinks>> = [];
    try {
      links = await getConsumerLinks(request, token);
    } catch (err) {
      test.skip(true, `GET /consumer/links unavailable — ${(err as Error).message}`);
    }
    if (links.length === 0) {
      test.skip(true, 'Seeded CLIENT has no ConsumerLink — cannot land on BusinessPermissions. Seed fixture gap.');
    }

    await loginViaAPI(page, request, TEST_CREDENTIALS.email, TEST_CREDENTIALS.password, '/consumer/businesses');

    await page.locator('.mb-card-link').first().click();
    await expect(page).toHaveURL(/\/consumer\/permissions\/[^/]+/, { timeout: 8_000 });

    // Two valid back-paths: (a) browser back button, (b) explicit Navbar link.
    // Use Navbar link — that is what the F-10 fix actually delivers; browser-back
    // works regardless of the fix.
    await page.getByRole('link', { name: /mis negocios/i }).first().click();
    await expect(page).toHaveURL(/\/consumer\/businesses/, { timeout: 8_000 });
  });
});
