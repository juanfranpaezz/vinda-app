/**
 * businessOnboardingAPI.js — API client para wizard de business onboarding.
 * (Pricing V4 — Fase D 2026-04-29)
 *
 * URLs en constantes al inicio — contract verification: grep estas strings en backend
 * antes de despachar (verification.md §5 contract check).
 *
 * PLAN_CAPS debe mantenerse en sync con SubscriptionPlan enum backend (Fase B).
 *   Single source of truth es el backend — si cambian los caps en Fase B, actualizar aquí.
 *   Riesgo: divergencia silente si se cambia solo uno de los dos. Mitigación V1.5: endpoint
 *   GET /api/public/plans/caps que retorna los caps desde el enum (elimina esta constante).
 *
 * Anti-tampering: backend siempre re-valida el plan y el snapshot de precio. El frontend es UI,
 *   no fuente de verdad de precios. Ver E-12, E-25.
 *
 * Refactor 2026-05-06 (CEO): submitWizard movido de /api/public/* a /api/owner/* (requiere JWT).
 *   getTierPreview sigue siendo público (/api/public/). Ver PO_REGISTER_FLOW_REFACTOR_2026-05-06.md.
 */

import { httpClient } from '../services/httpClient';

// Endpoints por visibilidad de auth
// submitWizard usa OWNER_BASE (requiere JWT — usuario logueado que va a crear empresa)
// getTierPreview usa PUBLIC_BASE (sin auth — landing page puede llamarlo sin login)
//
// IMPORTANT: httpClient.baseURL ya incluye /api (httpClient.js:23).
// Estas rutas NO deben incluir el prefix /api — de lo contrario se concatena
// como /api/api/owner/... → 404 "No static resource" en backend (R-37, 2026-05-08).
const OWNER_BASE = '/owner/business-onboarding';
// fetch nativo (no httpClient) — debe incluir /api/ explícito porque fetch no pasa por el interceptor de axios (R-37)
const PUBLIC_BASE = '/api/public/business-onboarding';

// ── Constantes de planes ─────────────────────────────────────────────────────

/**
 * PLAN_CAPS — capacidades y precios por plan.
 * Fuente local para UX inmediata (no depende de backend en vuelo).
 * Debe sincronizarse con SubscriptionPlan enum + PricingService en backend (Fase B).
 *
 * V1.5: reemplazar con GET /api/public/plans/caps para eliminar divergencia.
 */
export const PLAN_CAPS = {
  ESENCIAL: {
    maxBranches: 1,
    maxRoomsPerBranch: 1,
    maxProfessionals: 1,
    priceMonthly: 9900,
    priceAnnual: 8250,
    label: 'Esencial',
  },
  ASISTENTE: {
    maxBranches: 1,
    maxRoomsPerBranch: 3,
    maxProfessionals: 3,
    priceMonthly: 29900,
    priceAnnual: 24900,
    label: 'Asistente',
  },
  SECRETARIA: {
    maxBranches: 3,
    maxRoomsPerBranch: 5,
    maxProfessionals: 10,
    priceMonthly: 59900,
    priceAnnual: 49900,
    label: 'Secretaria',
  },
  OFICINA: {
    // Capacidad ilimitada — OFICINA no tiene techo cuantitativo en V1.0
    maxBranches: Infinity,
    maxRoomsPerBranch: Infinity,
    maxProfessionals: Infinity,
    priceMonthly: 99900,
    priceAnnual: 83200,
    label: 'Oficina',
  },
};

// ENTERPRISE_THRESHOLD hardcoded Q-D5-5=A. Si CEO ajusta el threshold post-launch,
//   es 1-line change en este archivo. NO dispersar este threshold en múltiples componentes.
export const ENTERPRISE_THRESHOLD = {
  maxBranches: 5,      // > 5 sucursales → Enterprise
  maxProfessionals: 30, // > 30 profesionales → Enterprise
};

// Threshold sobre-estimación Q-D5-6=B: si capacidad declarada cubre < 30% del plan elegido = warning.
//   Ej: 1 profe en OFICINA (100 profes max) = 1% → strong overestimate → WarningOverestimateModal.
//   Ej: 8 profes en SECRETARIA (10 max) = 80% → encaje OK (no warning).
//   Si CEO lo quiere configurable: ya está centralizado aquí — 1-line change.
export const OVERESTIMATE_THRESHOLD = 0.30;

// El orden importa: el algoritmo evalúa de menor a mayor tier.
// OFICINA es siempre el fallback cuando ninguno de los anteriores encaja.
const TIER_ORDER = ['ESENCIAL', 'ASISTENTE', 'SECRETARIA', 'OFICINA'];

// ── Algoritmo de deducción local ─────────────────────────────────────────────

/**
 * computeTierLocally — replica exacta del backend TierDeductionService.
 *
 * Lógica: el tier se determina por el mínimo plan que puede CONTENER
 * (sucursales, maxSalas, profesionales), incluyendo margen si planeaCrecer=true.
 *
 * planeaCrecer=true: suma 1 al conteo de profesionales para el cálculo (E-16).
 *   Ejemplo: 3 profes + planeaCrecer → evalúa como 4 → empuja de ASISTENTE (max 3) a SECRETARIA (max 10).
 *
 * Retorna: { tier: 'ESENCIAL'|'ASISTENTE'|'SECRETARIA'|'OFICINA', isEnterprise: boolean }
 *
 * @param {number} sucursales — cantidad de sucursales (>= 1)
 * @param {number[]} salasPorSucursal — array de salas por sucursal
 * @param {number} profesionales — cantidad total de profesionales (>= 1)
 * @param {boolean} planeaCrecer — si el usuario planea crecer este año (E-16)
 * @throws {Error} si sucursales < 1 o profesionales < 1 (defensive: CapacityStep ya valida antes de llegar aquí)
 */
export function computeTierLocally(sucursales, salasPorSucursal, profesionales, planeaCrecer = false) {
  // Defensive: CapacityStep ya valida, pero computeTierLocally se puede llamar
  // con valores de sessionStorage corrupta (E-03). Throw explícito mejor que NaN silente.
  if (typeof sucursales !== 'number' || sucursales < 1) {
    throw new Error(`computeTierLocally: sucursales inválido (${sucursales}). Mínimo 1.`);
  }
  if (typeof profesionales !== 'number' || profesionales < 1) {
    throw new Error(`computeTierLocally: profesionales inválido (${profesionales}). Mínimo 1.`);
  }

  // Usar Math.max de salas por sucursal — el plan debe poder contener la sucursal con más salas.
  // E-10: asimetría salas (ej: [4, 3]) → maxSalas = 4, no promedio 3.5.
  const maxSalas = Array.isArray(salasPorSucursal) && salasPorSucursal.length > 0
    ? Math.max(...salasPorSucursal)
    : 1; // Q-D5-1=A: forzar mínimo 1 sala (sala virtual = sala real para cómputo plan)

  // E-16: planeaCrecer=true → incrementar profesionales en 1 para el cálculo de tier.
  const efectiveProfesionales = planeaCrecer ? profesionales + 1 : profesionales;

  // Evaluar Enterprise ANTES del tier normal.
  // Q-D5-5=A: > 30 profes OR > 5 sucursales → isEnterprise=true.
  // Nota: usamos profesionales ORIGINAL (sin planeaCrecer) para Enterprise threshold —
  //   el negocio ya existe con esa capacidad real; el margen de crecimiento no es Enterprise.
  const isEnterprise =
    sucursales > ENTERPRISE_THRESHOLD.maxBranches ||
    profesionales > ENTERPRISE_THRESHOLD.maxProfessionals;

  // Evaluar tiers de menor a mayor — el primer tier que contiene la capacidad es el elegido.
  for (const tierKey of TIER_ORDER) {
    const caps = PLAN_CAPS[tierKey];

    // OFICINA tiene Infinity en los caps → siempre encaja (es el fallback)
    const fitsBranches = sucursales <= caps.maxBranches;
    const fitsRooms = maxSalas <= caps.maxRoomsPerBranch;
    const fitsProfessionals = efectiveProfesionales <= caps.maxProfessionals;

    if (fitsBranches && fitsRooms && fitsProfessionals) {
      return { tier: tierKey, isEnterprise };
    }
  }

  // Nunca debería llegar aquí (OFICINA es Infinity y siempre encaja).
  // Si llega, hay un bug en PLAN_CAPS — retornar OFICINA como fallback seguro.
  return { tier: 'OFICINA', isEnterprise };
}

/**
 * isStrongOverestimate — detecta si la capacidad declarada cubre < OVERESTIMATE_THRESHOLD del plan elegido.
 *
 * Usa profesionales como proxy más representativo de la "capacidad de negocio"
 * (es la dimension que más varía entre planes). Si el plan elegido es OFICINA (Infinity),
 * el ratio es 0 → siempre strong overestimate excepto cuando el negocio es Enterprise.
 *
 * @param {number} profesionales — capacidad declarada
 * @param {string} selectedPlan — clave del plan elegido (ESENCIAL|ASISTENTE|SECRETARIA|OFICINA)
 * @param {string} deducedPlan — plan deducido por el algoritmo
 * @returns {boolean}
 */
export function isStrongOverestimate(profesionales, selectedPlan, deducedPlan) {
  // Si el plan elegido es el mismo que el deducido, no hay sobre-estimación
  if (selectedPlan === deducedPlan) return false;

  const caps = PLAN_CAPS[selectedPlan];
  if (!caps) return false;

  // OFICINA tiene maxProfessionals=Infinity → ratio es 0 → siempre strong overestimate
  // (excepto si el plan deducido también es OFICINA, cubierto arriba)
  if (caps.maxProfessionals === Infinity) return true;

  const ratio = profesionales / caps.maxProfessionals;
  // Q-D5-6=B: warning si ratio < 30% (capacidad declarada cubre < 30% del plan elegido)
  return ratio < OVERESTIMATE_THRESHOLD;
}

/**
 * buildExtraCapacityLabel — genera el texto de "podrás sumar hasta N más" para WarningOverestimateModal.
 * Framing positivo (no "estás pagando de más").
 *
 * @param {number} profesionales
 * @param {string} selectedPlan
 * @returns {string|null}
 */
export function buildExtraCapacityLabel(profesionales, selectedPlan) {
  const caps = PLAN_CAPS[selectedPlan];
  if (!caps || caps.maxProfessionals === Infinity) return null;
  const extra = caps.maxProfessionals - profesionales;
  if (extra <= 0) return null;
  return `podrás sumar hasta ${extra} profesional${extra !== 1 ? 'es' : ''} más sin hacer upgrade`;
}

// ── HTTP client ───────────────────────────────────────────────────────────────

/**
 * submitWizard — POST /api/owner/business-onboarding/wizard
 *
 * Crea Company + TRIAL para el usuario logueado (requiere JWT).
 * Refactor 2026-05-06: movido de /api/public/* a /api/owner/* — el usuario ya está
 *   logueado como CLIENT, el backend extrae email/userId del JWT (no vienen en el body).
 *
 * Usa httpClient (axios) para inyección automática del Bearer token + manejo 401 refresh.
 *   Antes usaba fetch nativo (sin auth header) — eso era correcto para el endpoint público.
 *   Ahora el endpoint requiere auth → httpClient es la elección correcta.
 *
 * E-12 snapshot anti-tampering: incluir selectedPlanPriceArs para que el backend valide
 *   que el precio mostrado al usuario matchea el precio actual (±5% tolerance).
 *
 * Errores que el CALLER debe manejar (no se swallean aquí):
 *   412 PRECONDITION_FAILED → email del usuario no verificado aún
 *   409 CONFLICT            → este usuario ya tiene una empresa creada
 *   400 BAD_REQUEST         → plan inválido, price tampering, o validation error
 *   401 UNAUTHORIZED        → sesión expirada (httpClient intenta refresh automático)
 *
 * @param {Object} payload
 * @returns {Promise<{companyId: string, ownerId: string, trialEndsAt: string, alreadyExisted: boolean}>}
 * @throws {Error} con error.status para que CardOptionalStep distinga 409/412/400 de 500
 */
export async function submitWizard({
  businessName,
  sucursales,
  salasPorSucursal,
  profesionales,
  planeaCrecer,
  deducedPlan,
  selectedPlan,
  billingCycle,
  enterpriseRecommended,
  discountCode,
}) {
  // E-12: snapshot del precio al momento del confirm (anti-tampering).
  const cycle = billingCycle === 'ANNUAL' ? 'priceAnnual' : 'priceMonthly';
  const selectedPlanPriceArs = PLAN_CAPS[selectedPlan]?.[cycle] ?? null;

  // httpClient inyecta Authorization: Bearer <token> automáticamente (ver httpClient.js interceptor).
  // El backend extrae email y userId del JWT — NO van en el body (refactor 2026-05-06).
  const response = await httpClient.post(`${OWNER_BASE}/wizard`, {
    businessName,
    sucursales,
    salasPorSucursal,
    profesionales,
    planeaCrecer,
    deducedPlan,
    selectedPlan,
    billingCycle,
    enterpriseRecommended,
    selectedPlanPriceArs, // E-12 snapshot anti-tampering
    // discountCode: null = sin descuento (backend omite applyCode si null o blank).
    // Si el owner ingresó un código en Step 3 y el backend lo validó, va acá.
    discountCode: discountCode ?? null,
  });

  return response.data;
}

/**
 * validateDiscountCode — POST /api/owner/discount-codes/validate-wizard
 *
 * Preview del descuento en Step 3 (PlanResultStep) ANTES de confirmar el wizard.
 * Solo valida — NO persiste DiscountUsage. El applyCode ocurre en submitWizard (Step 4)
 * dentro de la misma transacción que crea la Company (atomicidad garantizada).
 *
 * Requiere JWT (OWNER role). La company se resuelve server-side desde el JWT.
 *
 * Usa OWNER_DISCOUNT_BASE que NO incluye /api (httpClient ya tiene /api en baseURL).
 *
 * @param {Object} params
 * @param {string} params.code - código de descuento ingresado por el owner
 * @param {string} params.planKey - plan seleccionado (ESENCIAL|ASISTENTE|SECRETARIA|OFICINA)
 * @param {string} params.billingCycle - MONTHLY|ANNUAL
 * @returns {Promise<{applied: boolean, finalAmount: number, discountAmount: number, originalAmount: number, reason: string, code: string}>}
 */
const OWNER_DISCOUNT_BASE = '/owner/discount-codes';

export async function validateDiscountCode({ code, planKey, billingCycle }) {
  const response = await httpClient.post(`${OWNER_DISCOUNT_BASE}/validate-wizard`, {
    code,
    planKey,
    billingCycle,
  });
  return response.data;
}

/**
 * getTierPreview — POST /api/public/business-onboarding/tier-preview
 *
 * Opcional: cross-check del tier deducido localmente vs el backend.
 * Si el backend está caído o da error, el caller usa el cálculo local (fallback silente).
 *
 * Sigue siendo PÚBLICO (sin auth) — útil para la landing page para calcular el plan
 * recomendado antes de que el usuario esté logueado. No se movió en el refactor 2026-05-06.
 *
 * @param {Object} capacidades
 * @returns {Promise<{tier: string}>}
 * @throws si network error — el caller silencia y usa computeTierLocally
 */
export async function getTierPreview({ sucursales, salasPorSucursal, profesionales, planeaCrecer }) {
  const res = await fetch(`${PUBLIC_BASE}/tier-preview`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ sucursales, salasPorSucursal, profesionales, planeaCrecer }),
  });

  if (!res.ok) {
    throw new Error(`getTierPreview failed: ${res.status}`);
  }

  return res.json();
}
