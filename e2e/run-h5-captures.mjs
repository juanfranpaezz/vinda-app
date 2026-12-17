// H5 visual audit script — runs setup + captures 4 flows for V1.0-Laura
// Created 2026-05-11 (audit visual real-env)
// Run from e2e/ folder: node ../.planning/h5-captures/run-h5-captures.mjs

import { chromium } from 'playwright';
import path from 'path';
import { fileURLToPath } from 'url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
// Script vive en e2e/ por dependencias playwright; las capturas persisten en .planning/h5-captures/
const CAPTURES_DIR = path.resolve(__dirname, '..', '.planning', 'h5-captures');
const FRONTEND = 'http://localhost:3000';
const TIMESTAMP = Date.now();
const TEST_EMAIL = `test-h5-${TIMESTAMP}@example.com`;
const TEST_PASS = 'Test12345!';
const TEST_NAME = 'Owner H5 Test';
const BUSINESS_NAME = 'Estudio H5 Test';

const findings = [];
const flows = { f1: null, f2: null, f3: null, f4: null };

function log(msg) {
  console.log(`[H5] ${msg}`);
}

async function safeClick(page, locator, desc, timeout = 5000) {
  try {
    await locator.click({ timeout });
    return true;
  } catch (e) {
    findings.push(`Click fallo: ${desc} (${e.message.split('\n')[0]})`);
    return false;
  }
}

async function screenshot(page, name) {
  const filePath = path.join(CAPTURES_DIR, name);
  await page.screenshot({ path: filePath, fullPage: true });
  log(`captura -> ${name}`);
  return filePath;
}

(async () => {
  const browser = await chromium.launch({ headless: true });
  const ctx = await browser.newContext({ viewport: { width: 1366, height: 900 } });
  const page = await ctx.newPage();

  // Capturar errores JS para diagnostico
  const jsErrors = [];
  page.on('pageerror', (err) => jsErrors.push(`pageerror: ${err.message}`));
  page.on('console', (msg) => {
    if (msg.type() === 'error') jsErrors.push(`console.error: ${msg.text().slice(0, 200)}`);
  });

  try {
    // ============ SETUP: REGISTRO ============
    log('Setup paso 1: registro');
    await page.goto(`${FRONTEND}/register`, { waitUntil: 'networkidle', timeout: 30000 });

    // Cookie banner — aceptar para que no intercepte clicks
    try {
      const cookieBtn = page.locator('.cookie-banner-overlay').getByRole('button').first();
      if (await cookieBtn.isVisible({ timeout: 3000 })) {
        await cookieBtn.click({ timeout: 3000 });
        await page.waitForTimeout(500);
        log('Cookie banner aceptado');
      }
    } catch (e) {
      // try alternative: any "aceptar" button
      try {
        await page.getByRole('button', { name: /aceptar|acepto|ok/i }).first().click({ timeout: 2000 });
      } catch {}
    }

    await screenshot(page, 'setup-01-register.png');

    await page.fill('input[name="name"]', TEST_NAME);
    await page.fill('input[name="email"]', TEST_EMAIL);
    await page.fill('input[name="password"]', TEST_PASS);
    await page.fill('input[name="confirmPassword"]', TEST_PASS);
    // checkbox legal
    await page.locator('input[type="checkbox"]').check();
    await page.click('button[type="submit"]');

    // esperar a que termine el registro y haga login auto
    try {
      await page.waitForURL(/\/(owner\/home|owner\/agenda|companies|consumer|verify-email|$)/, { timeout: 15000 });
    } catch (e) {
      findings.push(`Registro: no redirigio a destino esperado. URL actual: ${page.url()}`);
    }
    await screenshot(page, 'setup-02-post-register.png');
    log(`Post-registro URL: ${page.url()}`);

    // ============ LOGIN explicito (registro NO auto-loguea — verificado 2026-05-11) ============
    if (!page.url().includes('/owner') && !page.url().includes('/consumer')) {
      log('Login explicito');
      if (!page.url().includes('/login')) {
        await page.goto(`${FRONTEND}/login`, { waitUntil: 'networkidle', timeout: 15000 });
      }
      // cookie banner por si reaparece
      try {
        const cb = page.locator('.cookie-banner-overlay').getByRole('button').first();
        if (await cb.isVisible({ timeout: 1500 })) await cb.click({ timeout: 2000 });
      } catch {}
      await page.fill('input[name="email"]', TEST_EMAIL);
      await page.fill('input[name="password"]', TEST_PASS);
      await page.click('button[type="submit"]');
      try {
        await page.waitForURL(url => !url.toString().includes('/login'), { timeout: 15000 });
        log(`Login OK. URL: ${page.url()}`);
      } catch (e) {
        findings.push(`Login post-registro fallo: aun en ${page.url()}`);
      }
      await screenshot(page, 'setup-02b-post-login.png');
    }

    // ============ SETUP: WIZARD CREATE-BUSINESS ============
    log('Setup paso 2: wizard create-business');
    await page.goto(`${FRONTEND}/owner/create-business`, { waitUntil: 'networkidle', timeout: 30000 });
    await page.waitForTimeout(1000);
    await screenshot(page, 'setup-03-wizard-step1.png');

    // Step 1: businessName + EMPEZAR
    try {
      await page.fill('input[name="businessName"]', BUSINESS_NAME, { timeout: 5000 });
      await page.waitForTimeout(500);
      await page.getByRole('button', { name: /empezar|siguiente|continuar/i }).first().click({ timeout: 5000 });
    } catch (e) {
      findings.push(`Wizard step 1 fallo: ${e.message.split('\n')[0]}`);
    }

    // Step 2: capacities (1/1/1)
    await page.waitForTimeout(1500);
    try {
      await page.fill('input[name="sucursales"]', '1', { timeout: 5000 });
      await page.waitForTimeout(500);
      // CapacityStep auto-genera salas inputs. Si name="salas-0" no aparece, probar alternatives
      const salasInput = page.locator('input[name="salas-0"]').first();
      if (await salasInput.isVisible({ timeout: 2000 }).catch(() => false)) {
        await salasInput.fill('1', { timeout: 3000 });
      }
      await page.fill('input[name="profesionales"]', '1', { timeout: 3000 });
      await page.waitForTimeout(500);
      await screenshot(page, 'setup-04-wizard-step2.png');
      // El boton es "CALCULAR PLAN" en Step 2
      await page.getByRole('button', { name: /calcular plan|siguiente|continuar/i }).first().click({ timeout: 5000 });
    } catch (e) {
      findings.push(`Wizard step 2 fallo: ${e.message.split('\n')[0]}`);
    }

    // Step 3: plan result — boton "CONFIRMAR"
    await page.waitForTimeout(3500);
    await screenshot(page, 'setup-05-wizard-step3.png');
    try {
      const confirmBtn = page.getByRole('button', { name: /^confirmar$/i }).first();
      await confirmBtn.click({ timeout: 5000 });
    } catch (e) {
      findings.push(`Wizard step 3 fallo: ${e.message.split('\n')[0]}`);
    }

    // Step 4: card optional — saltar
    await page.waitForTimeout(3500);
    await screenshot(page, 'setup-06-wizard-step4.png');
    try {
      const skipBtn = page.getByRole('button', { name: /saltar/i }).first();
      await skipBtn.click({ timeout: 8000 });
    } catch (e) {
      findings.push(`Wizard step 4 (saltar) fallo: ${e.message.split('\n')[0]}`);
    }

    // Step 5 (AI) — saltar via header del wizard si esta, sino navegar a /owner/home
    await page.waitForTimeout(3000);
    await screenshot(page, 'setup-07-wizard-step5.png');
    try {
      const skipAi = page.getByRole('button', { name: /saltar/i }).first();
      if (await skipAi.isVisible({ timeout: 2000 })) {
        await skipAi.click({ timeout: 3000 });
        // dialog de confirmacion
        await page.waitForTimeout(800);
        const confirmSkip = page.getByRole('button', { name: /confirmar|si|aceptar|salir/i }).first();
        if (await confirmSkip.isVisible({ timeout: 2000 })) {
          await confirmSkip.click({ timeout: 3000 });
        }
      }
    } catch (e) {
      // best-effort
    }

    // navegar al panel
    await page.goto(`${FRONTEND}/owner/home`, { waitUntil: 'networkidle', timeout: 20000 });
    await page.waitForTimeout(1500);
    await screenshot(page, 'setup-08-owner-home.png');
    log(`Setup completo. URL: ${page.url()}`);

    // ============ FLOW 3: panel principal — tarjeta % listo (Bloque F) ============
    // Hacer este flujo antes que el del servicio porque ya estoy en /owner/home
    log('Flow 3: tarjeta % listo en panel');
    try {
      // Buscar la tarjeta del readiness
      const readinessTxt = page.getByText(/listo para cobrar|tu negocio est|payment readiness/i).first();
      const visible = await readinessTxt.isVisible({ timeout: 5000 }).catch(() => false);
      if (!visible) {
        findings.push('Flow 3: tarjeta de % listo NO se ve en /owner/home');
      }
    } catch (e) {
      findings.push(`Flow 3 check: ${e.message.split('\n')[0]}`);
    }
    flows.f3 = await screenshot(page, 'flow3-owner-home-readiness.png');

    // ============ SETUP servicio ============
    log('Setup paso 3: crear servicio multi-moneda');
    await page.goto(`${FRONTEND}/dashboard/services`, { waitUntil: 'networkidle', timeout: 20000 });
    await page.waitForTimeout(1500);
    await screenshot(page, 'setup-09-services-list.png');

    // Click "+ Nuevo Servicio"
    try {
      const newBtn = page.getByRole('button', { name: /\+\s*nuevo servicio|crear primer servicio|nuevo servicio/i }).first();
      await newBtn.click({ timeout: 5000 });
    } catch (e) {
      findings.push(`Boton "Nuevo servicio" no encontrado: ${e.message.split('\n')[0]}`);
    }
    await page.waitForTimeout(1500);
    await screenshot(page, 'setup-10-services-modal-empty.png');

    // ============ FLOW 1: form servicio multi-moneda con aviso USD ============
    log('Flow 1: form servicio multi-moneda con USD');
    try {
      // Llenar nombre — Input wrapper genera <input> con placeholder "Ej: Consulta Individual"
      const nameInput = page.getByPlaceholder('Ej: Consulta Individual').first();
      await nameInput.fill('Sesion psi prueba', { timeout: 5000 });

      // Duracion — id="durationMinutes"
      await page.locator('#durationMinutes').fill('50', { timeout: 5000 }).catch(() => {});

      // Marcar USD (ARS ya viene checked por default segun codigo line 49 arsEnabled: true)
      // El checkbox USD: <input type=checkbox> seguido de <span>USD (Dólares)</span>
      const usdLabel = page.locator('label.checkbox-label').filter({ hasText: 'USD' }).first();
      const usdCheckbox = usdLabel.locator('input[type="checkbox"]');
      if (!(await usdCheckbox.isChecked().catch(() => false))) {
        await usdLabel.click({ timeout: 3000 }).catch(() => {});
      }
      await page.waitForTimeout(1200);

      // llenar montos por id
      await page.locator('#arsAmount').fill('50000', { timeout: 3000 }).catch(() => {});
      await page.locator('#usdAmount').fill('80', { timeout: 3000 }).catch(() => {});

      await page.waitForTimeout(1000);
    } catch (e) {
      findings.push(`Flow 1 fill form: ${e.message.split('\n')[0]}`);
    }

    // captura del modal con aviso amarillo USD-sin-PayPal
    flows.f1 = await screenshot(page, 'flow1-service-multicurrency-usd-warning.png');

    // verificar presencia del cartel amarillo
    try {
      const usdWarning = page.getByText(/PayPal|para cobrar en d[oó]lares|necesit[aá]s PayPal/i).first();
      const visible = await usdWarning.isVisible({ timeout: 3000 }).catch(() => false);
      if (!visible) {
        findings.push('Flow 1: cartel amarillo "necesitas PayPal" NO visible al marcar USD');
      }
    } catch (e) {
      findings.push(`Flow 1 verify warning: ${e.message.split('\n')[0]}`);
    }

    // cerrar modal (sin guardar, no necesitamos persistencia para audit visual)
    await page.keyboard.press('Escape').catch(() => {});
    await page.waitForTimeout(800);

    // ============ FLOW 2: pestaña "Cómo cobro" ============
    log('Flow 2: pestana Como cobro');
    await page.goto(`${FRONTEND}/owner/company-settings?tab=integrations`, { waitUntil: 'networkidle', timeout: 20000 });
    await page.waitForTimeout(2500);
    flows.f2 = await screenshot(page, 'flow2-company-settings-como-cobro.png');

    try {
      const tabTxt = await page.getByText(/c[oó]mo cobro|como cobro/i).first().isVisible({ timeout: 3000 }).catch(() => false);
      if (!tabTxt) findings.push('Flow 2: texto "Como cobro" NO visible en la pestana');
      const mpBlock = await page.getByText(/mercado pago|pagos en pesos|pesos.*MP|MP/i).first().isVisible({ timeout: 3000 }).catch(() => false);
      const paypalBlock = await page.getByText(/PayPal|pagos en d[oó]lares/i).first().isVisible({ timeout: 3000 }).catch(() => false);
      const repartoBlock = await page.getByText(/reparto|profesionales|comisi[oó]n/i).first().isVisible({ timeout: 3000 }).catch(() => false);
      if (!mpBlock) findings.push('Flow 2: bloque MP/pesos NO visible');
      if (!paypalBlock) findings.push('Flow 2: bloque PayPal/dolares NO visible');
      if (!repartoBlock) findings.push('Flow 2: bloque Reparto NO visible');
    } catch (e) {
      findings.push(`Flow 2 verify blocks: ${e.message.split('\n')[0]}`);
    }

    // ============ FLOW 4: tutorial PayPal modal ============
    log('Flow 4: tutorial PayPal');
    try {
      const tutorialBtn = page.getByRole('button', { name: /ver tutorial paso a paso|ver tutorial|tutorial/i }).first();
      const tBtnVisible = await tutorialBtn.isVisible({ timeout: 3000 }).catch(() => false);
      if (tBtnVisible) {
        await tutorialBtn.click({ timeout: 3000 });
        await page.waitForTimeout(1200);
        await screenshot(page, 'flow4a-tutorial-step1.png');

        // click "Siguiente" 3 veces para llegar a paso 4
        for (let i = 0; i < 3; i++) {
          const next = page.getByRole('button', { name: /siguiente|next/i }).first();
          const v = await next.isVisible({ timeout: 1500 }).catch(() => false);
          if (v) {
            await next.click({ timeout: 2000 });
            await page.waitForTimeout(600);
          }
        }
        flows.f4 = await screenshot(page, 'flow4-tutorial-paypal-step4.png');

        // verificar leyenda de placeholder
        const placeholder = await page.getByText(/pendiente entrega|Captura del paso|placeholder/i).first().isVisible({ timeout: 2000 }).catch(() => false);
        if (!placeholder) findings.push('Flow 4: leyenda placeholder "Captura del paso X — pendiente entrega" NO visible');
      } else {
        findings.push('Flow 4: boton "Ver tutorial" PayPal NO encontrado en company-settings');
        flows.f4 = await screenshot(page, 'flow4-tutorial-paypal-NOT-FOUND.png');
      }
    } catch (e) {
      findings.push(`Flow 4: ${e.message.split('\n')[0]}`);
    }

    // ============ JS errors collected ============
    if (jsErrors.length > 0) {
      findings.push(`JS errors detectados: ${jsErrors.length}. Primeros 3: ${jsErrors.slice(0, 3).join(' | ')}`);
    }

    // ============ REPORT ============
    const report = {
      timestamp: new Date().toISOString(),
      email: TEST_EMAIL,
      flows,
      findings,
      jsErrors,
      finalUrl: page.url(),
    };

    const reportPath = path.join(CAPTURES_DIR, 'report.json');
    await import('fs').then(fs => fs.writeFileSync(reportPath, JSON.stringify(report, null, 2)));
    log(`\nReport guardado: ${reportPath}`);
    log(`Hallazgos: ${findings.length}`);
    findings.forEach((f, i) => log(`  ${i + 1}. ${f}`));

  } catch (e) {
    log(`ERROR FATAL: ${e.message}`);
    await screenshot(page, 'fatal-error.png').catch(() => {});
    findings.push(`ERROR FATAL: ${e.message}`);
  } finally {
    await browser.close();
  }
})();
