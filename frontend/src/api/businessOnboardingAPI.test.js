import { describe, it, expect, beforeEach, vi, afterEach } from 'vitest';
import {
  computeTierLocally,
  isStrongOverestimate,
  buildExtraCapacityLabel,
  submitWizard,
  getTierPreview,
  PLAN_CAPS,
  ENTERPRISE_THRESHOLD,
  OVERESTIMATE_THRESHOLD,
} from './businessOnboardingAPI';

/**
 * Tests de businessOnboardingAPI.js (Pricing V4 — Fase D 2026-04-29)
 *
 * Cobertura:
 *   - computeTierLocally: 11 casos del algoritmo (incluye E-16 planeaCrecer, E-10 maxSalas)
 *   - isStrongOverestimate: ratio < OVERESTIMATE_THRESHOLD
 *   - buildExtraCapacityLabel: texto positivo para WarningOverestimateModal
 *   - submitWizard: usa httpClient (axios) para /api/owner/* endpoint (refactor 2026-05-06)
 *     409/412 ahora son errores (no success). Testeamos que el caller recibe el error con .status.
 *   - getTierPreview: sigue usando fetch nativo (público, sin auth). error silente
 */

describe('computeTierLocally', () => {
  it('1×1×1 → ESENCIAL', () => {
    const { tier, isEnterprise } = computeTierLocally(1, [1], 1, false);
    expect(tier).toBe('ESENCIAL');
    expect(isEnterprise).toBe(false);
  });

  it('1×3×3 → ASISTENTE', () => {
    const { tier } = computeTierLocally(1, [3], 3, false);
    expect(tier).toBe('ASISTENTE');
  });

  it('3×5×10 → SECRETARIA', () => {
    const { tier } = computeTierLocally(3, [5, 5, 5], 10, false);
    expect(tier).toBe('SECRETARIA');
  });

  it('4×5×10 → OFICINA (sucursales excede SECRETARIA max 3)', () => {
    const { tier, isEnterprise } = computeTierLocally(4, [5, 5, 5, 5], 10, false);
    expect(tier).toBe('OFICINA');
    expect(isEnterprise).toBe(false); // 4 sucursales < 5 threshold, 10 profes < 30 threshold
  });

  it('6×10×50 → OFICINA + isEnterprise=true (threshold Q-D5-5=A: >5 suc OR >30 profes)', () => {
    const { tier, isEnterprise } = computeTierLocally(6, [10, 10, 10, 10, 10, 10], 50, false);
    expect(tier).toBe('OFICINA');
    expect(isEnterprise).toBe(true); // 6 > 5 threshold Y 50 > 30 threshold
  });

  it('Enterprise threshold: 5 sucursales + 29 profes → NO Enterprise (bordes exactos)', () => {
    // ENTERPRISE_THRESHOLD.maxBranches = 5 → > 5 dispara Enterprise. 5 exacto = NO Enterprise.
    const { isEnterprise } = computeTierLocally(5, [5, 5, 5, 5, 5], 29, false);
    expect(isEnterprise).toBe(false);
  });

  it('Enterprise threshold: 6 sucursales → isEnterprise=true independientemente de profes', () => {
    const { isEnterprise } = computeTierLocally(6, [1, 1, 1, 1, 1, 1], 1, false);
    expect(isEnterprise).toBe(true);
  });

  it('Enterprise threshold: 31 profes → isEnterprise=true independientemente de sucursales', () => {
    const { isEnterprise } = computeTierLocally(1, [1], 31, false);
    expect(isEnterprise).toBe(true);
  });

  it('planeaCrecer=true con 3 profes → considera margen (3+1=4 → empuja de ASISTENTE a SECRETARIA)', () => {
    // Sin planeaCrecer: 1 suc, 3 salas, 3 profes → ASISTENTE (maxProfessionals=3)
    const { tier: tierSin } = computeTierLocally(1, [3], 3, false);
    expect(tierSin).toBe('ASISTENTE');

    // Con planeaCrecer: evalúa como 4 profes → SECRETARIA (maxProfessionals=10)
    const { tier: tierCon } = computeTierLocally(1, [3], 3, true);
    expect(tierCon).toBe('SECRETARIA');
  });

  it('E-10: asimetría salas → usa maxSalas, no promedio', () => {
    // 2 sucursales: [4, 3] salas. maxSalas=4 > ASISTENTE.maxRoomsPerBranch=3 → SECRETARIA
    const { tier } = computeTierLocally(2, [4, 3], 5, false);
    expect(tier).toBe('SECRETARIA');
  });

  it('throws error on invalid sucursales (< 1)', () => {
    expect(() => computeTierLocally(0, [], 1, false)).toThrow();
    expect(() => computeTierLocally(-1, [], 1, false)).toThrow();
  });

  it('throws error on invalid profesionales (< 1)', () => {
    expect(() => computeTierLocally(1, [1], 0, false)).toThrow();
  });

  it('empty salasPorSucursal → defaults to 1 sala (Q-D5-1=A floor)', () => {
    // Si salasPorSucursal está vacío o no definido, usa 1 como fallback (sala virtual)
    const { tier } = computeTierLocally(1, [], 1, false);
    expect(tier).toBe('ESENCIAL');
  });
});

describe('isStrongOverestimate', () => {
  it('same plan as deduced → false (no overestimate)', () => {
    expect(isStrongOverestimate(2, 'ASISTENTE', 'ASISTENTE')).toBe(false);
  });

  it('1 profe en OFICINA → true (ratio 1/Infinity = 0 → strong)', () => {
    expect(isStrongOverestimate(1, 'OFICINA', 'ASISTENTE')).toBe(true);
  });

  it('8 profes en SECRETARIA (max 10) → false (ratio 80% > 30%)', () => {
    expect(isStrongOverestimate(8, 'SECRETARIA', 'ASISTENTE')).toBe(false);
  });

  it('1 profe en ASISTENTE (max 3) → false (ratio 33% > 30%)', () => {
    // 1/3 = 33.3% → NOT strong overestimate (threshold es < 30%)
    expect(isStrongOverestimate(1, 'ASISTENTE', 'ESENCIAL')).toBe(false);
  });

  it('1 profe en SECRETARIA (max 10) → true (ratio 10% < 30%)', () => {
    expect(isStrongOverestimate(1, 'SECRETARIA', 'ESENCIAL')).toBe(true);
  });

  it('unknown plan → false (safe default)', () => {
    expect(isStrongOverestimate(5, 'UNKNOWN_PLAN', 'ESENCIAL')).toBe(false);
  });
});

describe('buildExtraCapacityLabel', () => {
  it('1 profe en ASISTENTE → "podrás sumar hasta 2 profesionales más sin hacer upgrade"', () => {
    const label = buildExtraCapacityLabel(1, 'ASISTENTE');
    expect(label).toBe('podrás sumar hasta 2 profesionales más sin hacer upgrade');
  });

  it('3 profes en SECRETARIA → "podrás sumar hasta 7 profesionales más sin hacer upgrade"', () => {
    const label = buildExtraCapacityLabel(3, 'SECRETARIA');
    expect(label).toBe('podrás sumar hasta 7 profesionales más sin hacer upgrade');
  });

  it('OFICINA (Infinity) → null', () => {
    expect(buildExtraCapacityLabel(5, 'OFICINA')).toBeNull();
  });

  it('at max capacity → null (no extra)', () => {
    // 3 profes en ASISTENTE (max 3) → no hay margen
    expect(buildExtraCapacityLabel(3, 'ASISTENTE')).toBeNull();
  });

  it('singular "profesional" when extra=1', () => {
    // ESENCIAL maxProfessionals=1 → 0 profes sobrantes (user tiene 1 y max es 1)
    // Necesito un caso donde extra=1: usuario tiene 2 profes en SECRETARIA (max 10) → extra=8 (plural)
    // Para singular: usuario 0 profes... pero computeTierLocally requiere >=1.
    // Usar ASISTENTE con max=3, user=2 → extra=1
    const label = buildExtraCapacityLabel(2, 'ASISTENTE');
    expect(label).toBe('podrás sumar hasta 1 profesional más sin hacer upgrade');
    expect(label).toContain('profesional '); // singular, no "profesionales"
  });
});

describe('submitWizard', () => {
  // submitWizard usa httpClient (axios) desde refactor 2026-05-06.
  // No podemos stubGlobal fetch — mockeamos el módulo httpClient.
  // El httpClient inyecta el Bearer token automáticamente; el submit solo manda el payload.
  beforeEach(() => {
    vi.mock('../services/httpClient', () => ({
      httpClient: {
        post: vi.fn(),
      },
    }));
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  const basePayload = {
    businessName: 'Estudio Laura',
    sucursales: 1,
    salasPorSucursal: [3],
    profesionales: 2,
    planeaCrecer: false,
    deducedPlan: 'ASISTENTE',
    selectedPlan: 'ASISTENTE',
    billingCycle: 'MONTHLY',
    enterpriseRecommended: false,
  };

  it('returns parsed JSON on 201 (Company creada)', async () => {
    const { httpClient } = await import('../services/httpClient');
    httpClient.post.mockResolvedValueOnce({
      data: { companyId: 'c123', ownerId: 1, trialEndsAt: '2026-06-05', alreadyExisted: false },
    });

    const result = await submitWizard(basePayload);
    expect(result.companyId).toBe('c123');
    expect(result.trialEndsAt).toBe('2026-06-05');
  });

  it('throws error with status=409 when user already has company (refactor 2026-05-06)', async () => {
    // Refactor 2026-05-06: 409 ya NO es "success idempotente" — es error real.
    // El backend retorna 409 cuando el usuario logueado ya tiene empresa (Q6=A).
    // CardOptionalStep es responsable de manejar err.status === 409 → redirect al dashboard.
    const { httpClient } = await import('../services/httpClient');
    const axiosErr = Object.assign(new Error('Conflict'), { status: 409 });
    httpClient.post.mockRejectedValueOnce(axiosErr);

    await expect(submitWizard(basePayload)).rejects.toMatchObject({ status: 409 });
  });

  it('throws error with status=412 when email not verified (refactor 2026-05-06)', async () => {
    // 412 PRECONDITION_FAILED → email del usuario no verificado aún (Q5=A).
    // CardOptionalStep es responsable de manejar err.status === 412 → mostrar CTA verificación.
    const { httpClient } = await import('../services/httpClient');
    const axiosErr = Object.assign(new Error('Precondition Failed'), { status: 412 });
    httpClient.post.mockRejectedValueOnce(axiosErr);

    await expect(submitWizard(basePayload)).rejects.toMatchObject({ status: 412 });
  });

  it('throws on 500 (server error)', async () => {
    const { httpClient } = await import('../services/httpClient');
    const axiosErr = Object.assign(new Error('Internal Server Error'), { status: 500 });
    httpClient.post.mockRejectedValueOnce(axiosErr);

    await expect(submitWizard(basePayload)).rejects.toThrow();
  });

  it('includes selectedPlanPriceArs snapshot in payload (E-12 anti-tampering)', async () => {
    const { httpClient } = await import('../services/httpClient');
    httpClient.post.mockResolvedValueOnce({
      data: { companyId: 'c123', ownerId: 1, trialEndsAt: '2026-06-05', alreadyExisted: false },
    });

    await submitWizard({ ...basePayload, selectedPlan: 'ASISTENTE', billingCycle: 'MONTHLY' });

    // httpClient.post recibe (url, payload) — verificar el payload
    const callPayload = httpClient.post.mock.calls[0][1];
    expect(callPayload.selectedPlanPriceArs).toBe(PLAN_CAPS.ASISTENTE.priceMonthly);
    // email y password NO deben estar en el payload (refactor 2026-05-06)
    expect(callPayload.email).toBeUndefined();
    expect(callPayload.password).toBeUndefined();
  });

  it('includes annual price snapshot when billingCycle=ANNUAL', async () => {
    const { httpClient } = await import('../services/httpClient');
    httpClient.post.mockResolvedValueOnce({
      data: { companyId: 'c123', ownerId: 1, trialEndsAt: '2026-06-05', alreadyExisted: false },
    });

    await submitWizard({ ...basePayload, billingCycle: 'ANNUAL' });

    const callPayload = httpClient.post.mock.calls[0][1];
    expect(callPayload.selectedPlanPriceArs).toBe(PLAN_CAPS.ASISTENTE.priceAnnual);
  });

  it('calls the protected owner endpoint (not public)', async () => {
    const { httpClient } = await import('../services/httpClient');
    httpClient.post.mockResolvedValueOnce({
      data: { companyId: 'c123', ownerId: 1, trialEndsAt: '2026-06-05', alreadyExisted: false },
    });

    await submitWizard(basePayload);

    // Verificar que el primer argumento de httpClient.post contiene /owner/ (sin prefix /api/)
    // httpClient.baseURL ya incluye /api → la ruta NO debe repetir /api (bug R-37, 2026-05-08)
    const url = httpClient.post.mock.calls[0][0];
    expect(url).toContain('/owner/business-onboarding/wizard');
    expect(url).not.toContain('/public/');
    // Doble-prefix guard: asegura que la URL NO comienza con /api/ (sería /api/api/... en runtime)
    expect(url).not.toMatch(/^\/api\//);  // R-37 sentinel
  });
});

describe('getTierPreview', () => {
  beforeEach(() => {
    vi.stubGlobal('fetch', vi.fn());
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('returns tier from backend', async () => {
    fetch.mockResolvedValueOnce({
      ok: true,
      status: 200,
      json: () => Promise.resolve({ tier: 'SECRETARIA' }),
    });

    const result = await getTierPreview({ sucursales: 2, salasPorSucursal: [3, 3], profesionales: 5, planeaCrecer: false });
    expect(result.tier).toBe('SECRETARIA');
  });

  it('throws on non-ok (caller should silence)', async () => {
    fetch.mockResolvedValueOnce({
      ok: false,
      status: 503,
    });

    await expect(getTierPreview({ sucursales: 1, salasPorSucursal: [1], profesionales: 1, planeaCrecer: false }))
      .rejects.toThrow('getTierPreview failed: 503');
  });
});

describe('PLAN_CAPS constants', () => {
  it('all 4 plans have required price fields', () => {
    for (const plan of ['ESENCIAL', 'ASISTENTE', 'SECRETARIA', 'OFICINA']) {
      expect(PLAN_CAPS[plan].priceMonthly).toBeGreaterThan(0);
      expect(PLAN_CAPS[plan].priceAnnual).toBeGreaterThan(0);
      // Annual should be cheaper than monthly (2 months free)
      expect(PLAN_CAPS[plan].priceAnnual).toBeLessThan(PLAN_CAPS[plan].priceMonthly);
    }
  });

  it('ENTERPRISE_THRESHOLD values match Q-D5-5=A spec', () => {
    expect(ENTERPRISE_THRESHOLD.maxBranches).toBe(5);
    expect(ENTERPRISE_THRESHOLD.maxProfessionals).toBe(30);
  });

  it('OVERESTIMATE_THRESHOLD is 0.30 per Q-D5-6=B spec', () => {
    expect(OVERESTIMATE_THRESHOLD).toBe(0.30);
  });
});
