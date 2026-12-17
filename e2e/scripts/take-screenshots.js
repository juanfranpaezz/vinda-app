/**
 * take-screenshots.js
 * Generates landing page screenshots for hackathon submission materials.
 * Outputs to frontend/public/screenshots/
 *
 * Usage: node scripts/take-screenshots.js
 * Requires: @playwright/test installed in e2e/, frontend running on localhost:3000
 */

const { chromium } = require('@playwright/test');
const path = require('path');
const fs = require('fs');

const BASE_URL = 'http://localhost:3000';
const OUTPUT_DIR = path.resolve(__dirname, '../../frontend/public/screenshots');

async function main() {
  // Ensure output directory exists
  fs.mkdirSync(OUTPUT_DIR, { recursive: true });

  const browser = await chromium.launch({ headless: true });

  try {
    // ─── 1. OG Image: 1200x630 ───────────────────────────────────────────────
    console.log('[1/3] Taking OG image screenshot (1200x630)...');
    const ogPage = await browser.newPage();
    await ogPage.setViewportSize({ width: 1200, height: 630 });
    await ogPage.goto(BASE_URL, { waitUntil: 'networkidle', timeout: 30000 });
    await ogPage.waitForTimeout(1500);
    const ogPath = path.join(OUTPUT_DIR, 'og-image-landing.png');
    await ogPage.screenshot({ path: ogPath, clip: { x: 0, y: 0, width: 1200, height: 630 } });
    console.log(`   Saved: ${ogPath}`);
    await ogPage.close();

    // ─── 2. Hero desktop: 1440x900 above-the-fold ────────────────────────────
    console.log('[2/3] Taking hero desktop screenshot (1440x900)...');
    const heroPage = await browser.newPage();
    await heroPage.setViewportSize({ width: 1440, height: 900 });
    await heroPage.goto(BASE_URL, { waitUntil: 'networkidle', timeout: 30000 });
    await heroPage.waitForTimeout(1500);
    const heroPath = path.join(OUTPUT_DIR, 'hero-desktop.png');
    await heroPage.screenshot({ path: heroPath, clip: { x: 0, y: 0, width: 1440, height: 900 } });
    console.log(`   Saved: ${heroPath}`);
    await heroPage.close();

    // ─── 3. Mobile: 375x812 iPhone ───────────────────────────────────────────
    console.log('[3/3] Taking mobile screenshot (375x812 iPhone)...');
    const mobilePage = await browser.newPage();
    await mobilePage.setViewportSize({ width: 375, height: 812 });
    await mobilePage.goto(BASE_URL, { waitUntil: 'networkidle', timeout: 30000 });
    await mobilePage.waitForTimeout(1500);
    const mobilePath = path.join(OUTPUT_DIR, 'hero-mobile.png');
    await mobilePage.screenshot({ path: mobilePath, clip: { x: 0, y: 0, width: 375, height: 812 } });
    console.log(`   Saved: ${mobilePath}`);
    await mobilePage.close();

    console.log('\nDone. Screenshots saved to:');
    console.log(`  ${OUTPUT_DIR}`);
    fs.readdirSync(OUTPUT_DIR).forEach(f => console.log(`  - ${f}`));

  } finally {
    await browser.close();
  }
}

main().catch(err => {
  console.error('Screenshot script failed:', err);
  process.exit(1);
});
