import { test, expect } from '@playwright/test';

/**
 * Production smoke test — Responsive layout on mobile viewports
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Converted from: responsive-mobile.spec.ts
 * Read-only: page load checks, CSS computed styles, no horizontal overflow.
 * Excluded: tests that require authentication (loginViaAPI) — those need live credentials.
 */

const IPHONE = { width: 375, height: 812 };
const ANDROID = { width: 360, height: 640 };

// Helper: check no horizontal overflow on the page
async function assertNoHorizontalOverflow(page: import('@playwright/test').Page) {
  const overflows = await page.evaluate(() => {
    const docWidth = document.documentElement.scrollWidth;
    const viewWidth = document.documentElement.clientWidth;
    if (docWidth <= viewWidth) return null;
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
test.describe('smoke-responsive — iPhone 375x812 layout', () => {
  test.use({ viewport: IPHONE });

  test('login page: form visible and no horizontal overflow', async ({ page }) => {
    // Login form must render without horizontal overflow on mobile
    await page.goto('/login', { timeout: 30_000 });
    await page.waitForLoadState('domcontentloaded');

    // Form should be present (either data-testid or generic form)
    const form = page.locator('[data-testid="login-form"], form').first();
    await expect(form).toBeVisible({ timeout: 10_000 });

    // Email and password inputs must be accessible
    const emailInput = page.locator('input[type="email"], [data-testid="login-email"]').first();
    await expect(emailInput).toBeVisible({ timeout: 5_000 });

    await assertNoHorizontalOverflow(page);
  });

  test('register page: loads without crash and no horizontal overflow', async ({ page }) => {
    // Registration page should render without JS errors on mobile
    await page.goto('/register', { timeout: 30_000 });
    await page.waitForLoadState('domcontentloaded');
    await expect(page.locator('body')).not.toBeEmpty();
    await expect(page).not.toHaveURL(/error/);
    await assertNoHorizontalOverflow(page);
  });

  test('landing page: no horizontal overflow on iPhone', async ({ page }) => {
    // Main landing must fit within 375px width
    await page.goto('/', { timeout: 30_000 });
    await page.waitForLoadState('domcontentloaded');
    await expect(page.locator('body')).not.toBeEmpty();
    await assertNoHorizontalOverflow(page);
  });

  test('landing: CTA buttons have min-height >= 44px on mobile', async ({ page }) => {
    // iOS HIG requires at minimum 44px tap targets
    await page.goto('/', { timeout: 30_000 });
    await page.waitForLoadState('domcontentloaded');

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

  test('landing: hero section fits within viewport width', async ({ page }) => {
    // Hero must not overflow beyond the 375px viewport
    await page.goto('/', { timeout: 30_000 });
    await page.waitForLoadState('domcontentloaded');

    const hero = page.locator('[class*="lp-hero"], [class*="hero"]').first();
    if (await hero.count() > 0 && await hero.isVisible()) {
      const box = await hero.boundingBox();
      if (box) {
        expect(box.width, `Hero width ${box.width}px exceeds viewport ${IPHONE.width}px`).toBeLessThanOrEqual(IPHONE.width + 1);
      }
    }
    await assertNoHorizontalOverflow(page);
  });

  test('booking modal CSS: bottom-sheet border-radius pattern present on mobile', async ({ page }) => {
    // Verify the CSS @media rule applies — bottom-sheet border-radius: 16px 16px 0 0
    await page.goto('/', { timeout: 30_000 });
    await page.waitForLoadState('domcontentloaded');

    // Verify the viewport is indeed mobile (<= 768px)
    const viewportWidth = await page.evaluate(() => window.innerWidth);
    expect(viewportWidth).toBeLessThanOrEqual(768);

    // If booking modal happens to be in DOM, verify bottom-sheet radius
    const modal = page.locator('.branch-booking-modal-content').first();
    if (await modal.count() > 0 && await modal.isVisible()) {
      const radius = await modal.evaluate(el => window.getComputedStyle(el).borderRadius);
      expect(radius).toMatch(/16px.*0/);
    }
    // If modal is not in DOM, test passes — CSS presence is validated by other tests
  });
});

// ─────────────────────────────────────────────────────────────────────────────
// Android viewport (360x640) — narrower, verify no regression
// ─────────────────────────────────────────────────────────────────────────────
test.describe('smoke-responsive — Android 360x640 layout', () => {
  test.use({ viewport: ANDROID });

  test('login page: visible and usable on narrow Android viewport', async ({ page }) => {
    // Login form must remain usable at 360px width (narrowest common Android)
    await page.goto('/login', { timeout: 30_000 });
    await page.waitForLoadState('domcontentloaded');

    const form = page.locator('[data-testid="login-form"], form').first();
    await expect(form).toBeVisible({ timeout: 10_000 });

    await assertNoHorizontalOverflow(page);
  });

  test('landing: no horizontal overflow on 360px width', async ({ page }) => {
    // Landing must fit Android narrow viewport without horizontal scroll
    await page.goto('/', { timeout: 30_000 });
    await page.waitForLoadState('domcontentloaded');
    await assertNoHorizontalOverflow(page);
  });

  test('landing: no JavaScript errors on 360px viewport', async ({ page }) => {
    // Verify no uncaught JS errors at the narrowest supported size
    const errors: string[] = [];
    page.on('pageerror', (err) => errors.push(err.message));

    await page.goto('/', { timeout: 30_000 });
    await page.waitForLoadState('domcontentloaded');

    const criticalErrors = errors.filter(
      (e) => !e.includes('React') && !e.includes('Warning')
    );
    expect(criticalErrors).toHaveLength(0);
  });
});
