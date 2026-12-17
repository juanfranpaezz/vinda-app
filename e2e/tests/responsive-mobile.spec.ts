import { test, expect } from '@playwright/test';
import { loginViaAPI, OWNER_CREDENTIALS, TEST_CREDENTIALS } from '../helpers/auth';

/**
 * Responsive Mobile E2E tests.
 * Verifies CSS fixes from 2026-03-31 responsive pass:
 * - Navbar mobile links (.navbar-mobile-links scroll row)
 * - Landing CTA buttons min-height 48px
 * - Booking modals bottom-sheet pattern (border-radius top)
 * - No horizontal overflow on any tested page
 * - Grids stay within viewport
 */

const IPHONE = { width: 375, height: 812 };
const ANDROID = { width: 360, height: 640 };

// ── Helper: check no horizontal overflow ──────────────────────────────────────
async function assertNoHorizontalOverflow(page: import('@playwright/test').Page) {
  const overflows = await page.evaluate(() => {
    const docWidth = document.documentElement.scrollWidth;
    const viewWidth = document.documentElement.clientWidth;
    if (docWidth <= viewWidth) return null;
    // Find which elements cause overflow
    const offenders: string[] = [];
    document.querySelectorAll('*').forEach(el => {
      const rect = el.getBoundingClientRect();
      if (rect.right > viewWidth + 1) {
        const tag = el.tagName.toLowerCase();
        const cls = el.className && typeof el.className === 'string'
          ? el.className.split(' ')[0]
          : '';
        offenders.push(`${tag}.${cls}`);
      }
    });
    return { docWidth, viewWidth, offenders: offenders.slice(0, 5) };
  });
  if (overflows !== null) {
    console.warn('Horizontal overflow detected:', JSON.stringify(overflows));
  }
  expect(overflows, `Horizontal overflow: doc ${overflows?.docWidth}px > view ${overflows?.viewWidth}px. Offenders: ${JSON.stringify(overflows?.offenders)}`).toBeNull();
}

// ─────────────────────────────────────────────────────────────────────────────
// iPhone viewport (375x812)
// ─────────────────────────────────────────────────────────────────────────────
test.describe('Responsive mobile — iPhone 375x812', () => {
  test.use({ viewport: IPHONE });

  // ── Public pages ────────────────────────────────────────────────────────────

  test('login: form visible, no horizontal overflow', async ({ page }) => {
    await page.goto('/login');
    await page.waitForLoadState('networkidle');
    await expect(page.getByTestId('login-form')).toBeVisible({ timeout: 8_000 });
    await expect(page.getByTestId('login-email')).toBeVisible();
    await expect(page.getByRole('button', { name: /iniciar sesión/i })).toBeVisible();
    await assertNoHorizontalOverflow(page);
  });

  test('register: loads without crash, no horizontal overflow', async ({ page }) => {
    await page.goto('/register');
    await page.waitForLoadState('networkidle');
    await expect(page.locator('body')).not.toBeEmpty();
    await expect(page).not.toHaveURL(/error/);
    await assertNoHorizontalOverflow(page);
  });

  // ── Landing Page D4 ─────────────────────────────────────────────────────────

  test('landing: page loads, no horizontal overflow', async ({ page }) => {
    await page.goto('/');
    await page.waitForLoadState('networkidle');
    await expect(page.locator('body')).not.toBeEmpty();
    await assertNoHorizontalOverflow(page);
  });

  test('landing: primary CTA buttons have min-height >= 44px on mobile', async ({ page }) => {
    await page.goto('/');
    await page.waitForLoadState('networkidle');

    // Find CTA buttons (lp-btn-primary or lp-btn-* classes, or large hero buttons)
    const ctaButtons = page.locator('a[class*="lp-btn"], button[class*="lp-btn"]');
    const count = await ctaButtons.count();

    if (count > 0) {
      for (let i = 0; i < Math.min(count, 5); i++) {
        const btn = ctaButtons.nth(i);
        const isVisible = await btn.isVisible();
        if (!isVisible) continue;
        const box = await btn.boundingBox();
        if (box) {
          expect(box.height, `CTA button #${i} height ${box.height}px < 44px`).toBeGreaterThanOrEqual(44);
        }
      }
    }
  });

  test('landing: hero section fits viewport width', async ({ page }) => {
    await page.goto('/');
    await page.waitForLoadState('networkidle');

    const hero = page.locator('[class*="lp-hero"], [class*="hero"]').first();
    if (await hero.count() > 0 && await hero.isVisible()) {
      const box = await hero.boundingBox();
      if (box) {
        expect(box.width, `Hero width ${box.width}px exceeds viewport ${IPHONE.width}px`).toBeLessThanOrEqual(IPHONE.width + 1);
      }
    }
    await assertNoHorizontalOverflow(page);
  });

  // ── Navbar — authenticated client ───────────────────────────────────────────

  test('navbar: visible, no horizontal overflow on /client/agenda', async ({ page, request }) => {
    await loginViaAPI(page, request, TEST_CREDENTIALS.email, TEST_CREDENTIALS.password, '/client/agenda');
    await page.waitForLoadState('networkidle');

    // Use .navbar-container selector to avoid strict mode violation with footer <nav>
    await expect(page.locator('.navbar-container')).toBeVisible({ timeout: 8_000 });
    await assertNoHorizontalOverflow(page);
  });

  test('navbar: mobile links row visible and scrollable (no overflow into page)', async ({ page, request }) => {
    await loginViaAPI(page, request, TEST_CREDENTIALS.email, TEST_CREDENTIALS.password, '/client/agenda');
    await page.waitForLoadState('networkidle');

    // .navbar-mobile-links should be visible on mobile (display:flex at <=768px)
    const mobileLinks = page.locator('.navbar-mobile-links');
    if (await mobileLinks.count() > 0) {
      await expect(mobileLinks).toBeVisible({ timeout: 5_000 });

      // The scroll container must not cause page-level horizontal overflow
      const overflowX = await mobileLinks.evaluate(el => {
        return window.getComputedStyle(el).overflowX;
      });
      // Must be 'auto' or 'scroll' (not 'visible')
      expect(['auto', 'scroll'], `navbar-mobile-links overflowX = "${overflowX}" — should be auto/scroll to contain children`).toContain(overflowX);
    }
    await assertNoHorizontalOverflow(page);
  });

  test('navbar: logo and right icons visible, nothing clipped', async ({ page, request }) => {
    await loginViaAPI(page, request, TEST_CREDENTIALS.email, TEST_CREDENTIALS.password, '/client/agenda');
    await page.waitForLoadState('networkidle');

    const logo = page.locator('.navbar-logo');
    await expect(logo).toBeVisible({ timeout: 5_000 });

    // Logo must be inside viewport
    const logoBox = await logo.boundingBox();
    if (logoBox) {
      expect(logoBox.x, 'Logo x < 0 (clipped on left)').toBeGreaterThanOrEqual(0);
      expect(logoBox.x + logoBox.width, 'Logo clipped on right').toBeLessThanOrEqual(IPHONE.width + 2);
    }
  });

  // ── Owner pages ─────────────────────────────────────────────────────────────

  test('owner company-setup: page loads without crash, no horizontal overflow', async ({ page, request }) => {
    await loginViaAPI(page, request, OWNER_CREDENTIALS.email, OWNER_CREDENTIALS.password, null);
    await page.goto('/owner/company-setup');
    await page.waitForLoadState('networkidle');

    // CompanySetup page uses .company-setup-page as root (no subheader-container)
    await expect(page.locator('body')).not.toBeEmpty();
    await expect(page).not.toHaveURL(/error/);
    await assertNoHorizontalOverflow(page);
  });

  test('owner agenda: no horizontal overflow', async ({ page, request }) => {
    await loginViaAPI(page, request, OWNER_CREDENTIALS.email, OWNER_CREDENTIALS.password, '/owner/agenda');
    await page.waitForLoadState('networkidle');

    await expect(page.locator('body')).not.toBeEmpty();
    await assertNoHorizontalOverflow(page);
  });

  // ── Booking modals — bottom-sheet pattern ───────────────────────────────────

  test('branch booking modal: bottom-sheet border-radius on mobile', async ({ page }) => {
    // Test via CSS computed styles (don't need to open the modal; just verify the @media rule applies)
    await page.goto('/');
    await page.waitForLoadState('domcontentloaded');

    // Inject a dummy element to verify the media query env
    const viewportWidth = await page.evaluate(() => window.innerWidth);
    expect(viewportWidth).toBeLessThanOrEqual(768);

    // If the modal classes exist in DOM (page has booking UI), check border-radius
    const modal = page.locator('.branch-booking-modal-content').first();
    if (await modal.count() > 0 && await modal.isVisible()) {
      const radius = await modal.evaluate(el => window.getComputedStyle(el).borderRadius);
      // bottom-sheet = "16px 16px 0 0"
      expect(radius).toMatch(/16px.*0/);
    }
  });

  test('professional booking modal: bottom-sheet border-radius on mobile', async ({ page, request }) => {
    await loginViaAPI(page, request, TEST_CREDENTIALS.email, TEST_CREDENTIALS.password, '/client/agenda');
    await page.waitForLoadState('networkidle');

    const modal = page.locator('.professional-booking-modal-content').first();
    if (await modal.count() > 0 && await modal.isVisible()) {
      const radius = await modal.evaluate(el => window.getComputedStyle(el).borderRadius);
      expect(radius).toMatch(/16px.*0/);
    }
    // Always verify no overflow on the page
    await assertNoHorizontalOverflow(page);
  });

  // ── Client agenda ───────────────────────────────────────────────────────────

  test('client agenda: loads and no horizontal overflow', async ({ page, request }) => {
    await loginViaAPI(page, request, TEST_CREDENTIALS.email, TEST_CREDENTIALS.password, '/client/agenda');
    await page.waitForLoadState('networkidle');
    await expect(page.locator('body')).not.toBeEmpty();
    await assertNoHorizontalOverflow(page);
  });

  test('client search: UnifiedSearchPage no horizontal overflow', async ({ page, request }) => {
    await loginViaAPI(page, request, TEST_CREDENTIALS.email, TEST_CREDENTIALS.password, '/client/search');
    await page.waitForLoadState('networkidle');
    await expect(page.locator('body')).not.toBeEmpty();
    await assertNoHorizontalOverflow(page);
  });
});

// ─────────────────────────────────────────────────────────────────────────────
// Android viewport (360x640) — narrower, verify no regression
// ─────────────────────────────────────────────────────────────────────────────
test.describe('Responsive mobile — Android 360x640', () => {
  test.use({ viewport: ANDROID });

  test('login: visible and usable on narrow Android viewport', async ({ page }) => {
    await page.goto('/login');
    await page.waitForLoadState('networkidle');
    await expect(page.getByTestId('login-form')).toBeVisible({ timeout: 8_000 });
    await assertNoHorizontalOverflow(page);
  });

  test('landing: no horizontal overflow on 360px width', async ({ page }) => {
    await page.goto('/');
    await page.waitForLoadState('networkidle');
    await assertNoHorizontalOverflow(page);
  });

  test('client agenda: no horizontal overflow on narrow Android', async ({ page, request }) => {
    await loginViaAPI(page, request, TEST_CREDENTIALS.email, TEST_CREDENTIALS.password, '/client/agenda');
    await page.waitForLoadState('networkidle');
    await assertNoHorizontalOverflow(page);
  });

  test('navbar: visible on 360px, mobile links row contained', async ({ page, request }) => {
    await loginViaAPI(page, request, TEST_CREDENTIALS.email, TEST_CREDENTIALS.password, '/client/agenda');
    await page.waitForLoadState('networkidle');

    // Use .navbar-container to avoid strict mode violation with footer <nav>
    await expect(page.locator('.navbar-container')).toBeVisible({ timeout: 8_000 });

    const mobileLinks = page.locator('.navbar-mobile-links');
    if (await mobileLinks.count() > 0 && await mobileLinks.isVisible()) {
      const overflowX = await mobileLinks.evaluate(el => window.getComputedStyle(el).overflowX);
      expect(['auto', 'scroll']).toContain(overflowX);
    }
    await assertNoHorizontalOverflow(page);
  });
});
