/**
 * wizard-tier-deduction.spec.ts — E2E spec para el wizard de onboarding de negocios.
 *
 * Cubre: /owner/create-business (BusinessOnboardingWizard) — Steps 1-4 + backend endpoints.
 *
 * Refactor 2026-05-06 (CEO): el wizard pasó de ruta pública /registro-negocio a ruta protegida
 * /owner/create-business (post-login). Los tests UI ahora usan storageState del CLIENT
 * (creado por auth.setup.ts) para acceder al wizard como un usuario logueado que va a crear empresa.
 *
 * Arquitectura: spec mixto UI + API.
 *   - Tests 1-3 (happy path + upgrade flow + enterprise): UI end-to-end via page (CLIENT auth required).
 *   - Tests 4-5 (security: plan mismatch + price tampering): API-only via request.
 *     Razón: los ataques ocurren al nivel del POST /wizard, no del UI; probarlos
 *     directamente es más robusto y no depende del estado de la página.
 *     NOTA: si el backend mueve el endpoint público a uno protegido (refactor backend post-2026-05-06),
 *     estos tests requerirán Authorization header — actualizar entonces.
 *   - Test 6 (UX-LOCK "Saltar"): UI verificación de elemento siempre visible.
 *
 * Precondiciones para los tests UI (TC-01, TC-02, TC-03, TC-06):
 *   - Backend corriendo en E2E_API_URL (default: http://127.0.0.1:8080)
 *   - Frontend corriendo en E2E_BASE_URL (default: http://localhost:3000)
 *   - La ruta /owner/create-business existe y está protegida (requiere JWT cliente).
 *   - storageState client.json generado por auth.setup.ts (project=setup corre primero).
 *
 * Precondición para tests API (TC-04, TC-05):
 *   - Backend corriendo en E2E_API_URL
 *   - POST /api/owner/business-onboarding/wizard accesible (requiere JWT — ver getClientToken())
 *   - Usuario test@gmail.com (E2E_TEST_EMAIL) existente en DB SIN empresa previa
 *
 * Ejecución:
 *   npx playwright test tests/business-onboarding/wizard-tier-deduction.spec.ts --project=api
 *   npx playwright test tests/business-onboarding/wizard-tier-deduction.spec.ts --project=chromium
 *
 * Nota: TC-01/02/03/06 requieren frontend+backend levantados + setup (project=chromium).
 *       TC-04/05 son API-only (project=api, solo necesita backend).
 *
 * Bugs detectados durante spec writing — ver SMOKE_WIZ_01_2026-05-06.md.
 */

import { test, expect } from '@playwright/test';

// Wizard URL — refactor CEO 2026-05-06: /registro-negocio (public) → /owner/create-business (protected)
const WIZARD_URL = '/owner/create-business';

const API_BASE = process.env.E2E_API_URL ?? 'http://127.0.0.1:8080/api';

// ── Helpers ────────────────────────────────────────────────────────────────────

/**
 * Llena Step 1 (WelcomeStep) con un nombre de negocio y avanza.
 * Precondición: la página ya está en /owner/create-business (Step 1 visible).
 */
async function fillStep1(page: import('@playwright/test').Page, businessName: string) {
  // WelcomeStep: input name="businessName", botón "Empezar"
  await page.locator('input[name="businessName"]').fill(businessName);
  // CTA "Empezar" — disabled hasta min 2 chars (UX wizard 5.3 inline validation)
  await expect(page.getByRole('button', { name: /empezar/i })).toBeEnabled({ timeout: 5_000 });
  await page.getByRole('button', { name: /empezar/i }).click();
}

/**
 * Llena Step 2 (CapacityStep) con la capacidad indicada y avanza.
 * Precondición: Step 2 visible.
 *
 * Para 1 sucursal: salasPorSucursal = [N] (solo 1 input visible, name="salas-0").
 * Para 2+ sucursales: salasPorSucursal = [N1, N2, ...] (inputs separados por sucursal).
 */
async function fillStep2(
  page: import('@playwright/test').Page,
  opts: { sucursales: number; salasPorSucursal: number[]; profesionales: number; planeaCrecer?: boolean }
) {
  const { sucursales, salasPorSucursal, profesionales, planeaCrecer = false } = opts;

  // Sucursales — aparece primero (Bloque 1)
  await page.locator('input[name="sucursales"]').fill(String(sucursales));

  // Salas — aparece después de ingresar sucursales válidas (UX progresivo: se muestra cuando sucursales >= 1)
  // Esperar que aparezca el input de salas (progresive reveal)
  await page.waitForSelector('input[name="salas-0"]', { timeout: 5_000 });

  if (sucursales === 1) {
    await page.locator('input[name="salas-0"]').fill(String(salasPorSucursal[0] ?? 1));
  } else {
    for (let i = 0; i < sucursales; i++) {
      await page.locator(`input[name="salas-${i}"]`).fill(String(salasPorSucursal[i] ?? 1));
    }
  }

  // Profesionales (Bloque 3)
  await page.locator('input[name="profesionales"]').fill(String(profesionales));

  // Checkbox "planeo crecer" (opcional)
  if (planeaCrecer) {
    const checkbox = page.locator('input[type="checkbox"]').first();
    if (!(await checkbox.isChecked())) {
      await checkbox.click();
    }
  }

  // CTA "Calcular plan" — disabled hasta que todos los campos son válidos (D3=C)
  await expect(page.getByRole('button', { name: /calcular plan/i })).toBeEnabled({ timeout: 5_000 });
  await page.getByRole('button', { name: /calcular plan/i }).click();
}

/**
 * Construye un payload mínimo válido para POST /api/owner/business-onboarding/wizard.
 *
 * Refactor 2026-05-06: el endpoint ahora requiere JWT (bearer token).
 *   email y password se ELIMINARON del body — vienen del JWT del usuario logueado.
 *   El backend extrae email/userId del SecurityContext.
 *
 * Usar getClientToken() para obtener el JWT antes de llamar a la API.
 */
function buildWizardPayload(overrides: Record<string, unknown> = {}) {
  return {
    businessName: `Test Biz ${Date.now()}`,
    sucursales: 1,
    salasPorSucursal: [1],
    profesionales: 1,
    planeaCrecer: false,
    deducedPlan: 'ESENCIAL',
    selectedPlan: 'ESENCIAL',
    billingCycle: 'MONTHLY',
    enterpriseRecommended: false,
    // E-12 snapshot anti-tampering: precio real del plan ESENCIAL mensual
    selectedPlanPriceArs: 9900,
    ...overrides,
  };
}

/**
 * Obtiene un JWT de CLIENT haciendo login vía API.
 * TC-04/TC-05 son API-only y necesitan el Bearer token para el endpoint protegido
 * /api/owner/business-onboarding/wizard (refactor 2026-05-06).
 *
 * Usa las credenciales de test@gmail.com (CLIENT — sin empresa creada).
 * Si el login falla (backend no levantado), el test falla con error descriptivo.
 */
async function getClientToken(request: import('@playwright/test').APIRequestContext): Promise<string> {
  const loginRes = await request.post(`${API_BASE}/auth/login`, {
    data: {
      email: process.env.E2E_TEST_EMAIL ?? 'test@gmail.com',
      password: process.env.E2E_TEST_PASSWORD ?? 'Coco1010',
    },
    headers: { 'Content-Type': 'application/json' },
  });
  if (!loginRes.ok()) {
    throw new Error(
      `getClientToken: login falló ${loginRes.status()} — ¿backend corriendo en ${API_BASE}?`
    );
  }
  const body = await loginRes.json();
  return body.token as string;
}

// ── Test Suite ─────────────────────────────────────────────────────────────────

test.describe('Wizard de onboarding — deducción de tier y seguridad', () => {
  // Refactor 2026-05-06: wizard ahora es protected post-login.
  // Los tests UI (TC-01/02/03/06) usan storageState del CLIENT para autenticarse.
  // Si el storageState no existe (auth.setup.ts skipped), los tests UI fallarán con 401 redirect.
  // TC-04/05 son API-only — no usan storageState.
  test.use({ storageState: 'playwright/.auth/client.json' });

  // ── TC-01: Happy path — 1 sucursal + 1 sala + 1 profesional → ESENCIAL ──────
  //
  // Verifica el flujo completo desde Step 1 hasta Step 4 (CardOptionalStep).
  // Algoritmo: 1 suc (≤1), 1 sala (≤1), 1 prof (≤1) → tier ESENCIAL.
  // UX-LOCK: precio aparece solo en Step 3 (PlanResultStep), nunca en vivo en Step 2.

  test('TC-01: happy path ESENCIAL — 1 suc / 1 sala / 1 prof → tier ESENCIAL → submit OK', async ({ page }) => {
    await page.goto(WIZARD_URL);
    await page.waitForLoadState('networkidle');

    // ── Step 1: WelcomeStep ──────────────────────────────────────────────────
    await expect(page.getByText(/bienvenida\/o a vinda/i)).toBeVisible({ timeout: 10_000 });
    await fillStep1(page, 'Estudio Laura Pilates');

    // ── Step 2: CapacityStep ─────────────────────────────────────────────────
    await expect(page.getByText(/contanos sobre tu negocio/i)).toBeVisible({ timeout: 10_000 });
    await fillStep2(page, { sucursales: 1, salasPorSucursal: [1], profesionales: 1 });

    // ── Step 3: PlanResultStep — precio aparece SOLO acá (UX-LOCK) ───────────
    // Esperamos el plan card con nombre del plan
    await expect(page.getByText(/te recomendamos el plan/i)).toBeVisible({ timeout: 15_000 });

    // El plan recomendado debe ser ESENCIAL para esta configuración
    // Plan card: el nombre del plan aparece en letras grandes (planNameStyle)
    const planCard = page.locator('[style*="border: 2px solid"]').first()
      .or(page.locator('[style*="border:2px solid"]').first());

    // Buscar el texto "Esencial" en la card de plan
    await expect(page.getByText(/esencial/i).first()).toBeVisible({ timeout: 10_000 });

    // Precio debe ser visible — $9.900/mes para ESENCIAL mensual
    // UX-LOCK: el precio aparece SOLO en Step 3 (no en Step 2)
    await expect(page.getByText(/9\.900|9,900/i).first()).toBeVisible({ timeout: 5_000 });

    // CTA principal "Confirmar y empezar 30 días gratis"
    const ctaConfirmar = page.getByRole('button', { name: /confirmar y empezar/i });
    await expect(ctaConfirmar).toBeVisible();
    await ctaConfirmar.click();

    // ── Step 4: CardOptionalStep — auto-submit crea Company ─────────────────
    // El step 4 auto-submite al montar → muestra spinner "Creando tu cuenta..."
    // luego muestra las opciones de tarjeta (V1.0 placeholder)
    await expect(
      page.getByText(/activá tu plan/i).or(page.getByText(/creando tu cuenta/i))
    ).toBeVisible({ timeout: 15_000 });

    // UX-LOCK: "Saltar por ahora" SIEMPRE visible en Step 4
    await expect(
      page.getByRole('button', { name: /saltar por ahora/i })
    ).toBeVisible({ timeout: 15_000 });
  });

  // ── TC-02: Tier upgrade — 3 suc + 5 salas + 8 profes → SECRETARIA ──────────
  //
  // Algoritmo: 3 suc (≤3), max(5,5,5)=5 salas (≤5), 8 prof (≤10) → tier SECRETARIA.
  // Verifica que el UX muestra el plan correcto en Step 3 sin testear el submit.

  test('TC-02: tier upgrade SECRETARIA — 3 suc / 5 salas / 8 prof → plan SECRETARIA visible', async ({ page }) => {
    await page.goto(WIZARD_URL);
    await page.waitForLoadState('networkidle');

    // Step 1
    await expect(page.getByText(/bienvenida\/o a vinda/i)).toBeVisible({ timeout: 10_000 });
    await fillStep1(page, 'Centro Médico Tres Sucursales');

    // Step 2 — 3 sucursales con 5 salas cada una, 8 profesionales
    await expect(page.getByText(/contanos sobre tu negocio/i)).toBeVisible({ timeout: 10_000 });
    await fillStep2(page, {
      sucursales: 3,
      salasPorSucursal: [5, 5, 5],
      profesionales: 8,
    });

    // Step 3 — debe mostrar "Secretaria"
    await expect(page.getByText(/te recomendamos el plan/i)).toBeVisible({ timeout: 15_000 });
    await expect(page.getByText(/secretaria/i).first()).toBeVisible({ timeout: 10_000 });

    // Precio SECRETARIA mensual: $59.900
    await expect(page.getByText(/59\.900|59,900/i).first()).toBeVisible({ timeout: 5_000 });

    // Override dropdown debe estar presente (Decisión D=B: escape hatch visible)
    await expect(page.locator('#plan-override-select')).toBeVisible();
  });

  // ── TC-03: Enterprise threshold — 100 profesionales → modal Enterprise ───────
  //
  // Algoritmo: 100 prof > 30 → isEnterprise=true → EnterpriseModal abierto por defecto (E-04).
  // El modal es SOFT (Q-D5-4=B) — 2 CTAs, no bloquea self-service.

  test('TC-03: enterprise threshold — 100 profes → EnterpriseModal aparece con 2 CTAs', async ({ page }) => {
    await page.goto(WIZARD_URL);
    await page.waitForLoadState('networkidle');

    // Step 1
    await expect(page.getByText(/bienvenida\/o a vinda/i)).toBeVisible({ timeout: 10_000 });
    await fillStep1(page, 'Gran Empresa Enterprise');

    // Step 2 — 1 sucursal, 1 sala, 100 profesionales (supera Enterprise threshold=30)
    await expect(page.getByText(/contanos sobre tu negocio/i)).toBeVisible({ timeout: 10_000 });
    await fillStep2(page, { sucursales: 1, salasPorSucursal: [1], profesionales: 100 });

    // Step 3 — EnterpriseModal debe abrirse por defecto (E-04)
    // El modal tiene role="dialog" y aria-labelledby="enterprise-modal-title"
    await expect(page.getByRole('dialog')).toBeVisible({ timeout: 10_000 });

    // Título del modal Enterprise
    await expect(
      page.getByText(/tu negocio es grande/i)
    ).toBeVisible({ timeout: 5_000 });

    // CTA 1: "Arrancar con plan OFICINA ahora" (self-serve — Q-D5-4=B)
    await expect(
      page.getByRole('button', { name: /arrancar con plan oficina/i })
    ).toBeVisible();

    // CTA 2: "Hablar primero con el equipo de VINDA" (CEO directiva 2026-04-28)
    await expect(
      page.getByRole('button', { name: /hablar primero/i })
    ).toBeVisible();

    // Verificar que el modal es SOFT — se puede cerrar (no hard-block)
    await page.keyboard.press('Escape');
    await expect(page.getByRole('dialog')).not.toBeVisible({ timeout: 3_000 });
  });

  // ── TC-04: Plan upgrade bypass — deducido ESENCIAL pero selectedPlan=OFICINA → 400 ─
  //
  // Seguridad backend: el servidor re-valida que selectedPlan sea compatible con
  // la capacidad real (no confiar en el frontend). Si el usuario manda selectedPlan=OFICINA
  // con capacidad de ESENCIAL, el backend debe rechazarlo con 400.
  //
  // Refactor 2026-05-06: el endpoint movió de /api/public/* a /api/owner/* (requiere JWT).
  //   El test ahora hace login previo para obtener el Bearer token (CLIENT sin empresa).
  //
  // NOTA PARA EL REVISOR: si este test retorna 201 en lugar de 400, significa que el
  // backend NO valida plan mismatch — es un bug de seguridad (permite plan upgrade bypass).
  // Si retorna 401 → el token no se está inyectando correctamente (revisar getClientToken).
  // Documentar hallazgos en SMOKE_WIZ_01_2026-05-06.md si falla.

  test('TC-04 (API): plan upgrade bypass — ESENCIAL capacity + selectedPlan=OFICINA → 400', async ({ request }) => {
    // Refactor 2026-05-06: endpoint protegido requiere JWT CLIENT.
    // getClientToken hace login con test@gmail.com y retorna el Bearer token.
    const token = await getClientToken(request);

    const payload = buildWizardPayload({
      sucursales: 1,
      salasPorSucursal: [1],
      profesionales: 1,
      deducedPlan: 'ESENCIAL',          // lo que el algoritmo dedujo
      selectedPlan: 'OFICINA',           // override fraudulento al plan más caro
      selectedPlanPriceArs: 99900,       // precio OFICINA — consistente para no mezclar errores
    });

    // /api/owner/* (protegido) — email y password eliminados del body (vienen del JWT)
    const res = await request.post(`${API_BASE}/owner/business-onboarding/wizard`, {
      data: payload,
      headers: {
        'Content-Type': 'application/json',
        'Authorization': `Bearer ${token}`,
      },
    });

    // Backend DEBE rechazar un plan superior al que la capacidad justifica.
    // 400 = validación fallida. Si retorna 201, el backend acepta el bypass → bug.
    // Si retorna 409, el usuario ya tiene empresa (test DB dirty) — no es fallo de esta validación.
    expect(
      res.status(),
      `TC-04: backend debe rechazar ESENCIAL-capacity con plan OFICINA. ` +
      `Status actual: ${res.status()}. Si es 201 → bug seguridad: plan-upgrade bypass sin validación. ` +
      `Si es 409 → test DB dirty: test@gmail.com ya tiene empresa (ejecutar con DB limpia).`
    ).toBe(400);
  });

  // ── TC-05: Price tampering — selectedPlanPriceArs=1 → 400 ─────────────────
  //
  // E-12 anti-tampering: el frontend envía un snapshot del precio al momento del confirm.
  // El backend valida que el precio enviado sea igual al precio real del plan (±5% tolerance).
  // Un atacante que modifique selectedPlanPriceArs=1 debe ser rechazado con 400.
  //
  // Refactor 2026-05-06: el endpoint movió de /api/public/* a /api/owner/* (requiere JWT).
  //
  // NOTA: si el backend no implementa validación de precio (aún en fase C/D),
  // este test podría retornar 201. En ese caso es un bug conocido por diseño —
  // documentar como TODO en SMOKE_WIZ_01_2026-05-06.md.

  test('TC-05 (API): price tampering — selectedPlanPriceArs=1 → 400 hard-reject', async ({ request }) => {
    // Refactor 2026-05-06: endpoint protegido requiere JWT CLIENT.
    const token = await getClientToken(request);

    const payload = buildWizardPayload({
      sucursales: 1,
      salasPorSucursal: [1],
      profesionales: 1,
      deducedPlan: 'ESENCIAL',
      selectedPlan: 'ESENCIAL',
      selectedPlanPriceArs: 1,           // precio tampered — real es 9900
    });

    // /api/owner/* (protegido) — email y password eliminados del body (vienen del JWT)
    const res = await request.post(`${API_BASE}/owner/business-onboarding/wizard`, {
      data: payload,
      headers: {
        'Content-Type': 'application/json',
        'Authorization': `Bearer ${token}`,
      },
    });

    // Backend DEBE validar selectedPlanPriceArs vs precio real del plan (E-12).
    // Si retorna 201 → la validación de precio no está activa → bug/TODO post-FIX-PENTEST-BATCH.
    // Si retorna 409 → test DB dirty: test@gmail.com ya tiene empresa (ejecutar con DB limpia).
    expect(
      res.status(),
      `TC-05: backend debe rechazar precio 1 ARS para plan ESENCIAL (precio real: 9900). ` +
      `Status actual: ${res.status()}. Si es 201 → price tampering validation no implementada aún (E-12 pendiente).` +
      `Si es 409 → test DB dirty: test@gmail.com ya tiene empresa.`
    ).toBe(400);
  });

  // ── TC-06: UX-LOCK "Saltar por ahora" — siempre visible en Step 4 ──────────
  //
  // UX-LOCK (INVESTIGATION_WIZARD sec 0 + Chargebee): trials sin tarjeta convierten 2x más.
  // El botón "Saltar por ahora" debe estar visible SIEMPRE en Step 4, nunca disabled ni oculto.
  //
  // Este test navega hasta Step 4 vía UI para verificar la presencia del botón en el DOM.
  // No hace click (el submit auto del Step 4 requiere backend running).

  test('TC-06 (UX-LOCK): "Saltar por ahora" siempre visible en Step 4', async ({ page }) => {
    await page.goto(WIZARD_URL);
    await page.waitForLoadState('networkidle');

    // Step 1
    await expect(page.getByText(/bienvenida\/o a vinda/i)).toBeVisible({ timeout: 10_000 });
    await fillStep1(page, 'Negocio UX Lock Test');

    // Step 2
    await expect(page.getByText(/contanos sobre tu negocio/i)).toBeVisible({ timeout: 10_000 });
    await fillStep2(page, { sucursales: 1, salasPorSucursal: [1], profesionales: 1 });

    // Step 3 — confirmar para avanzar al Step 4
    await expect(page.getByText(/te recomendamos el plan/i)).toBeVisible({ timeout: 15_000 });
    await page.getByRole('button', { name: /confirmar y empezar/i }).click();

    // Step 4: esperar a que aparezca el spinner o el contenido del step
    await expect(
      page.getByText(/activá tu plan/i).or(page.getByText(/creando tu cuenta/i)).or(page.getByText(/empezar mi prueba/i))
    ).toBeVisible({ timeout: 20_000 });

    // UX-LOCK: "Saltar por ahora" DEBE estar visible
    // [UX-LOCK] Saltar siempre visible — INVESTIGATION_WIZARD Chargebee (trials sin tarjeta 2x conversión)
    const skipBtn = page.getByRole('button', { name: /saltar por ahora/i });

    // Esperar a que el submit async termine (loading → done state) antes de verificar
    // El botón aparece una vez que el state es 'done' (Company creada exitosamente)
    await expect(skipBtn).toBeVisible({ timeout: 30_000 });

    // Verificar que el botón NO está disabled — siempre clickeable
    await expect(skipBtn).toBeEnabled();
  });

});
