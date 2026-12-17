import { useState, useEffect, useCallback } from 'react';

/**
 * useWizardState — estado global del wizard de business onboarding (Pricing V4 — Fase D 2026-04-29).
 *
 * Storage strategy: sessionStorage (NO localStorage).
 * Auto-save sessionStorage no localStorage: limpieza automática al cerrar tab evita data antigua
 * persistida indefinidamente. Server-side persist solo después de step 4 (tarjeta) confirmar
 * — no leak de drafts incompletos (Fase D).
 *
 * Edge case 5.2 (UX wizard): user refresca/cierra browser mid-wizard → al volver con sessionStorage
 * presente, banner "Recuperamos tus respuestas hasta el paso N. ¿Seguir o empezar de nuevo?".
 * El componente consumer es responsable de mostrar el banner; este hook solo expone hasSavedState().
 *
 * Shape del estado (single source of truth para el wizard):
 *   {
 *     step: 1 | 2 | 3 | 4 | 5,        // step actual
 *     businessName: string,             // step 1
 *     sucursales: number,               // step 2 (default null hasta que el user contesta — Decisión CEO 3=C sin defaults)
 *     salasPorSucursal: number[],       // step 2 (length === sucursales)
 *     profesionales: number,            // step 2
 *     planeaCrecer: boolean,            // step 2 (checkbox "planeo sumar más este año")
 *     // Step 3-4 (Fase D):
 *     deducedPlan: string|null,         // plan calculado por computeTierLocally() — nunca modificado por el user
 *     selectedPlan: string|null,        // selectedPlan puede diferir de deducedPlan si el usuario usó el override dropdown (Decisión D=B).
 *                                       // Backend persiste selectedPlan como Company.subscriptionPlan y deducedPlan en onboardingMetadata
 *                                       // para análisis post-launch (D5 §3.3).
 *     billingCycle: 'MONTHLY'|'ANNUAL', // toggle anual/mensual — default MONTHLY (D5 §2 Fase D)
 *     enterpriseRecommended: boolean,   // true si usuario superó ENTERPRISE_THRESHOLD (analytics Q-D5-5=A)
 *     companyId: string|null,           // seteado tras submit exitoso del wizard en Step 4
 *   }
 *
 * Sin defaults: sucursales/salasPorSucursal/profesionales arrancan null (no 1) — Decisión CEO 3=C.
 * El botón "Calcular plan" queda disabled hasta que TODOS estén respondidos.
 *
 * @param {Object} opts overrides para tests (ej: skipRestore: true)
 * @returns {{state, setStep, setField, reset, hasSavedState, isStep2Valid, isStep3Valid}}
 */
const STORAGE_KEY = 'vinda_wizard_state';

const initialState = {
  step: 1,
  businessName: '',
  sucursales: null,                // null = no respondido aún (CEO Decisión 3=C: sin defaults)
  salasPorSucursal: [],            // empty hasta que sucursales se setee
  profesionales: null,             // null = no respondido aún
  planeaCrecer: false,
  // Campos Step 3-4 (Fase D 2026-04-29):
  deducedPlan: null,               // resultado de computeTierLocally() — read-only, nunca override directo
  selectedPlan: null,              // puede diferir de deducedPlan si user usó override dropdown (D=B)
  billingCycle: 'MONTHLY',         // toggle anual/mensual — default MONTHLY per D5 §2 Fase D
  enterpriseRecommended: false,    // true si usuario superó threshold Q-D5-5=A (analytics)
  companyId: null,                 // string|null — seteado tras submit exitoso del wizard en Step 4
  // Descuento (wizard-descuento 2026-05-17):
  discountCode: null,              // string|null — código aplicado validado en Step 3
  discountApplied: false,          // true si el backend validó el código y mostró precio con descuento
  discountAmount: null,            // BigDecimal como número — descuento en ARS calculado por backend
  discountFinalAmount: null,       // precio final con descuento en ARS
};

/**
 * Load saved wizard state from sessionStorage. Returns null if none/invalid.
 */
function loadFromStorage() {
  try {
    const raw = sessionStorage.getItem(STORAGE_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw);
    // Defensive: validate shape (avoid runtime crashes if sessionStorage has stale schema)
    if (typeof parsed?.step !== 'number') return null;
    if (typeof parsed?.businessName !== 'string') return null;
    return { ...initialState, ...parsed };
  } catch {
    return null;
  }
}

function saveToStorage(state) {
  try {
    sessionStorage.setItem(STORAGE_KEY, JSON.stringify(state));
  } catch {
    // sessionStorage may be disabled (private browsing) — fail silent, wizard still works in-memory
  }
}

function clearStorage() {
  try {
    sessionStorage.removeItem(STORAGE_KEY);
  } catch {
    // ignored
  }
}

export default function useWizardState(opts = {}) {
  // Lazy init: read sessionStorage once on mount, fallback to initialState
  const [state, setState] = useState(() => {
    if (opts.skipRestore) return initialState;
    const restored = loadFromStorage();
    return restored ?? initialState;
  });

  // Auto-save on every state change. Defer with microtask to avoid sync write storms during typing.
  useEffect(() => {
    saveToStorage(state);
  }, [state]);

  const setStep = useCallback((step) => {
    setState((prev) => ({ ...prev, step }));
  }, []);

  /**
   * setField — generic field updater.
   * Special handling: when setting `sucursales`, resize `salasPorSucursal` array to match,
   * preserving prior values when possible (Edge 5.1: user retrocede después del Step 2).
   */
  const setField = useCallback((field, value) => {
    setState((prev) => {
      const next = { ...prev, [field]: value };
      if (field === 'sucursales') {
        const n = typeof value === 'number' && value > 0 ? value : 0;
        const prevSalas = prev.salasPorSucursal ?? [];
        // Preserve previous salas values when resizing (not reset to 1) — UX 5.1 mandate
        next.salasPorSucursal = Array.from({ length: n }, (_, i) =>
          prevSalas[i] !== undefined ? prevSalas[i] : null
        );
      }
      return next;
    });
  }, []);

  /**
   * setSalaForBranch — set rooms for a specific branch index (0-based).
   * Used by Edge 5.9 (asimetría salas: 2+ sucursales muestra inputs separados).
   */
  const setSalaForBranch = useCallback((branchIdx, value) => {
    setState((prev) => {
      const salas = [...(prev.salasPorSucursal ?? [])];
      salas[branchIdx] = value;
      return { ...prev, salasPorSucursal: salas };
    });
  }, []);

  const reset = useCallback(() => {
    clearStorage();
    setState(initialState);
  }, []);

  const hasSavedState = useCallback(() => {
    return loadFromStorage() !== null;
  }, []);

  /**
   * isStep2Valid: TODOS los inputs deben tener valor válido (>=1).
   * CEO Decisión 3=C: sin defaults, botón "Calcular plan" disabled hasta full.
   */
  const isStep2Valid = useCallback(() => {
    if (typeof state.sucursales !== 'number' || state.sucursales < 1) return false;
    if (typeof state.profesionales !== 'number' || state.profesionales < 1) return false;
    if (!Array.isArray(state.salasPorSucursal) || state.salasPorSucursal.length !== state.sucursales) return false;
    // Cada sucursal debe tener salas válidas (>=1, no null)
    return state.salasPorSucursal.every((s) => typeof s === 'number' && s >= 1);
  }, [state]);

  /**
   * isStep3Valid: el usuario tiene un plan seleccionado.
   * El CTA "Confirmar" en Step 3 queda activo en cuanto hay selectedPlan.
   * El plan se deduce automáticamente al llegar a Step 3, así que en práctica
   * este check siempre es true una vez que PlanResultStep hizo computeTierLocally().
   */
  const isStep3Valid = useCallback(() => {
    return state.selectedPlan !== null;
  }, [state.selectedPlan]);

  return {
    state,
    setStep,
    setField,
    setSalaForBranch,
    reset,
    hasSavedState,
    isStep2Valid,
    isStep3Valid,
  };
}
