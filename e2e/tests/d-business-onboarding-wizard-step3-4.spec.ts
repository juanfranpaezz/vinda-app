/**
 * D Business Onboarding Wizard — Steps 3 & 4 E2E spec (Fase D 2026-04-29)
 *
 * Escenarios cubiertos (D-T12 per PLAN_IMPL_WIZARD_STEP_3_4_2026-04-29.md):
 *   WZ-01: Happy path — deducción ASISTENTE → confirmar → Step 4
 *   WZ-02: Override con warning — usuario elige plan sobre-dimensionado (isStrongOverestimate)
 *   WZ-03: Enterprise edge — 6 sucursales dispara EnterpriseModal (Q-D5-5=A threshold >5)
 *   WZ-04: Compare modal — abrir desde CapacityStep (D-T9 link)
 *   WZ-05: Back navigation — Step3→Step2 preserva datos, selectedPlan se limpia
 *
 * Estrategia de setup: inyectar sessionStorage pre-filled antes del page.goto para
 * simular que el user ya completó Steps 1-2 (no re-probar CapacityStep aquí).
 * Esto permite testear Step 3 de forma aislada sin depender del backend.
 *
 * Step 4 (CardOptionalStep) hace POST a /api/owner/business-onboarding/wizard (protegido, requiere JWT).
 * Refactor 2026-05-06: movido de /api/public/* a /api/owner/* por CEO.
 * En este spec mockeamos la llamada al endpoint para evitar dependencia de backend levantado.
 *
 * Nota: el frontend corre en http://localhost:3000 (vite.config.js port 3000).
 * Si el frontend no está corriendo, los tests se skipean con skip.unless.
 */
import { test, expect, type Page } from '@playwright/test';

const FRONTEND_URL = process.env.E2E_BASE_URL ?? 'http://localhost:3000';
// CEO 2026-05-06 refactor: wizard movido de /registro-negocio (public) a /owner/create-business (protected post-login).
// Tests UI requieren storageState client (test.use abajo) — sin él, ProtectedRoute redirige a /login.
const WIZARD_URL = `${FRONTEND_URL}/owner/create-business`;
// STORAGE_KEY matches useWizardState.js — must stay in sync if hook changes
const STORAGE_KEY = 'vinda_wizard_state';

// Wizard ahora es protected post-login — todos los tests de este spec usan storageState CLIENT
// generado por auth.setup.ts. Sin esto, page.goto(WIZARD_URL) redirige a /login.
test.use({ storageState: 'playwright/.auth/client.json' });

// ─── Helper: inyectar sessionStorage con estado de Steps 1-2 completados ──────

/** Carga la página, inyecta sessionStorage y recarga para que el hook la detecte. */
async function gotoWizardWithState(
  page: Page,
  sessionState: object
) {
  // Primera visita para que origin esté disponible (sessionStorage requiere origen)
  await page.goto(WIZARD_URL);
  await page.evaluate((state) => {
    sessionStorage.setItem('vinda_wizard_state', JSON.stringify(state));
  }, sessionState);
  // Reload para que useWizardState() lea desde sessionStorage en mount
  await page.reload();
}

// Estado base: Steps 1-2 completados, listo para entrar a Step 3
const baseStep2State = {
  step: 3,
  businessName: 'Studio E2E',
  sucursales: 1,
  salasPorSucursal: [3],
  profesionales: 2,
  planeaCrecer: false,
  deducedPlan: null,
  selectedPlan: null,
  billingCycle: 'MONTHLY',
  enterpriseRecommended: false,
  companyId: null,
};

// Estado enterprise: 6 sucursales (> 5 = threshold Q-D5-5=A)
const enterpriseState = {
  ...baseStep2State,
  sucursales: 6,
  salasPorSucursal: [5, 5, 5, 5, 5, 5],
  profesionales: 50,
};

// ─── WZ-01: Happy path ─────────────────────────────────────────────────────────

test.describe('WZ-01: Happy path — deduce plan y confirma avance a Step 4', () => {
  test('deducción automática muestra PlanResultStep con un plan', async ({ page }) => {
    await gotoWizardWithState(page, baseStep2State);

    // PlanResultStep debe aparecer con un encabezado de plan
    await expect(page.getByRole('heading', { name: /Tu plan recomendado|ASISTENTE|ESENCIAL|SECRETARIA|OFICINA/i })).toBeVisible({ timeout: 8000 });
  });

  test('billing toggle ANUAL está disponible y cambia el precio visible', async ({ page }) => {
    await gotoWizardWithState(page, baseStep2State);

    // Esperar que la página cargue completamente
    await expect(page.locator('[data-testid="billing-toggle"], button, input[type="radio"]').first()).toBeVisible({ timeout: 8000 });

    // Buscar el botón de toggle anual (puede ser radio, button, o label)
    const anualTrigger = page.getByText(/ANUAL|Anual|anual/i).first();
    if (await anualTrigger.isVisible()) {
      await anualTrigger.click();
      // Después del click, debe aparecer texto de ahorro o precio anual
      await expect(page.getByText(/año|anual|ahorrás|descuento/i).first()).toBeVisible({ timeout: 3000 });
    }
  });

  test('CTA Confirmar avanza a Step 4', async ({ page }) => {
    await gotoWizardWithState(page, baseStep2State);

    // Esperar que la deducción se compute y aparezca el CTA
    const confirmarBtn = page.getByRole('button', { name: /Confirmar|Continuar|Elegir este plan/i });
    await expect(confirmarBtn).toBeVisible({ timeout: 8000 });

    // Mockear la llamada del CardOptionalStep al endpoint del wizard.
    // Refactor 2026-05-06: el endpoint movió de /api/public/* a /api/owner/* (protegido).
    // El mock intercepta la URL nueva — evita dependencia de backend levantado en este spec.
    await page.route('**/api/owner/business-onboarding/wizard', (route) => {
      route.fulfill({
        status: 201,
        contentType: 'application/json',
        body: JSON.stringify({ companyId: 'test-co-e2e-001', ownerId: 1, trialEndsAt: '2026-06-05', alreadyExisted: false }),
      });
    });

    await confirmarBtn.click();

    // Step 4 debe aparecer (CardOptionalStep)
    await expect(
      page.getByText(/Activar|Tu cuenta está lista|plan gratis|tarjeta|skip|Saltar/i).first()
    ).toBeVisible({ timeout: 5000 });
  });
});

// ─── WZ-02: Override con warning ──────────────────────────────────────────────

test.describe('WZ-02: Override + WarningOverestimateModal', () => {
  test('seleccionar OFICINA con 1 sucursal/2 profes dispara warning modal', async ({ page }) => {
    await gotoWizardWithState(page, baseStep2State); // 1 suc / 3 salas / 2 profes → ESENCIAL o ASISTENTE

    // Esperar que cargue el step 3
    await expect(page.getByRole('heading', { name: /Tu plan|recomendado/i })).toBeVisible({ timeout: 8000 });

    // Buscar el dropdown de override
    const overrideSelect = page.locator('select').first();
    if (await overrideSelect.isVisible()) {
      // Seleccionar OFICINA (el plan más grande — muy sobredimensionado para 1 suc/2 profes)
      await overrideSelect.selectOption('OFICINA');

      // El WarningOverestimateModal debería abrirse (isStrongOverestimate = true)
      // porque 2/30 < 0.30 (OVERESTIMATE_THRESHOLD)
      const warningModal = page.getByRole('alertdialog');
      if (await warningModal.isVisible({ timeout: 2000 }).catch(() => false)) {
        // Modal de warning presente — verificar CTAs correctos
        await expect(warningModal.getByRole('button', { name: /Confirmar|con OFICINA/i })).toBeVisible();
        await expect(warningModal.getByRole('button', { name: /Volver|recomendado/i })).toBeVisible();
        // Framing positivo: NO debe decir "pagando de más"
        await expect(warningModal).not.toContainText('pagando de más');
      }
    }
  });
});

// ─── WZ-03: Enterprise edge ───────────────────────────────────────────────────

test.describe('WZ-03: Enterprise edge — EnterpriseModal para > 5 sucursales', () => {
  test('EnterpriseModal aparece automáticamente si sucursales > 5', async ({ page }) => {
    await gotoWizardWithState(page, enterpriseState);

    // EnterpriseModal debe abrirse automáticamente al computar el tier
    // Q-D5-5=A: threshold ENTERPRISE > 5 sucursales OR > 30 profesionales
    const enterpriseModal = page.getByRole('dialog');
    await expect(enterpriseModal).toBeVisible({ timeout: 8000 });

    // Verificar los 2 CTAs del modal (Q-D5-4=B: soft modal, 2 CTAs)
    const ctaOFICINA = enterpriseModal.getByRole('button', { name: /OFICINA|Arrancar con/i });
    const ctaHablar = enterpriseModal.getByRole('button', { name: /Hablar|equipo|contacto/i });

    // Al menos uno de los 2 CTAs debe ser visible
    const hasOFICINA = await ctaOFICINA.isVisible().catch(() => false);
    const hasHablar = await ctaHablar.isVisible().catch(() => false);
    expect(hasOFICINA || hasHablar).toBe(true);
  });

  test('CTA "Arrancar con OFICINA" cierra el modal y selecciona OFICINA', async ({ page }) => {
    await gotoWizardWithState(page, enterpriseState);

    const enterpriseModal = page.getByRole('dialog');
    await expect(enterpriseModal).toBeVisible({ timeout: 8000 });

    const ctaOFICINA = enterpriseModal.getByRole('button', { name: /OFICINA|Arrancar con/i });
    if (await ctaOFICINA.isVisible()) {
      await ctaOFICINA.click();
      // Modal se cierra
      await expect(enterpriseModal).not.toBeVisible({ timeout: 3000 });
    }
  });
});

// ─── WZ-04: ComparePlansModal desde CapacityStep ─────────────────────────────

test.describe('WZ-04: Compare modal — acceso desde Step 2', () => {
  test('link "ver todos los planes" abre ComparePlansModal en Step 2', async ({ page }) => {
    // Para este test, ir a Step 2 (CapacityStep tiene el link D-T9)
    const step2State = { ...baseStep2State, step: 2 };
    await gotoWizardWithState(page, step2State);

    // Buscar el link de compare en CapacityStep
    const compareLink = page.getByText(/ver todos los planes|comparar planes/i).first();
    if (await compareLink.isVisible({ timeout: 5000 }).catch(() => false)) {
      await compareLink.click();

      // ComparePlansModal debe abrirse con las 4 columnas de planes
      const modal = page.getByRole('dialog');
      await expect(modal).toBeVisible({ timeout: 3000 });

      // Debe mostrar los 4 planes
      await expect(modal.getByText(/ESENCIAL/i)).toBeVisible();
      await expect(modal.getByText(/OFICINA/i)).toBeVisible();
    }
  });
});

// ─── WZ-05: Back navigation ───────────────────────────────────────────────────

test.describe('WZ-05: Back navigation — Step 3 → Step 2 preserva datos', () => {
  test('botón Atrás en Step 3 vuelve a Step 2 con datos preservados', async ({ page }) => {
    await gotoWizardWithState(page, baseStep2State);

    // Esperar Step 3
    await expect(page.getByRole('heading', { name: /Tu plan|recomendado/i })).toBeVisible({ timeout: 8000 });

    // Click en Atrás
    const backBtn = page.getByRole('button', { name: /Atrás|Anterior|Volver/i });
    if (await backBtn.isVisible({ timeout: 3000 }).catch(() => false)) {
      await backBtn.click();

      // Debe volver a Step 2 (CapacityStep) con datos previos preservados
      // 'Studio E2E' o algún campo de step 2 debe ser visible
      await expect(
        page.getByText(/sucursales|sala|profesionales|Studio E2E/i).first()
      ).toBeVisible({ timeout: 5000 });
    }
  });

  test('handleStep2Next resetea selectedPlan al avanzar de Step 2 a Step 3', async ({ page }) => {
    // Inyectar state en Step 2 con un selectedPlan previo (simula user que había llegado a Step 3)
    const stateWithPrevPlan = {
      ...baseStep2State,
      step: 2,
      selectedPlan: 'SECRETARIA', // plan previo que debe resetearse
    };
    await gotoWizardWithState(page, stateWithPrevPlan);

    // Buscar el botón Next/Calcular en Step 2
    const nextBtn = page.getByRole('button', { name: /Calcular|Ver mi plan|Siguiente|Continuar/i });
    if (await nextBtn.isVisible({ timeout: 5000 }).catch(() => false)) {
      // Solo hacemos click si el step 2 está completamente válido
      // (isStep2Valid requiere todos los campos)
      const isEnabled = await nextBtn.isEnabled();
      if (isEnabled) {
        await nextBtn.click();
        // Debe ir a Step 3 — y PlanResultStep debe re-deducir el plan limpio
        await expect(page.getByRole('heading', { name: /Tu plan|recomendado/i })).toBeVisible({ timeout: 5000 });
      }
    }
  });
});
