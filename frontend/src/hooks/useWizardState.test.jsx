import { describe, it, expect, beforeEach } from 'vitest';
import { renderHook, act } from '@testing-library/react';
import useWizardState from './useWizardState';

/**
 * Tests del hook useWizardState (Pricing V4 — Fase D 2026-04-29).
 *
 * Cobertura:
 *   - Initial state es el esperado (CEO Decisión 3=C: sin defaults — todos null/empty)
 *   - setStep cambia el step
 *   - setField actualiza campos arbitrarios (incluyendo campos Fase D: selectedPlan, billingCycle)
 *   - setField('sucursales', N) resize automático del array salasPorSucursal preservando valores
 *   - setSalaForBranch actualiza una sucursal específica (Edge 5.9)
 *   - reset borra sessionStorage y restaura initial
 *   - Auto-save: cambios se persisten a sessionStorage
 *   - Restore: hook re-mount con sessionStorage previo restaura el estado
 *   - isStep2Valid: valida solo cuando todos los campos tienen valores >= 1
 *   - isStep3Valid: valida cuando selectedPlan !== null (Fase D)
 */

const STORAGE_KEY = 'vinda_wizard_state';

beforeEach(() => {
  // Cada test arranca con sessionStorage limpio
  sessionStorage.clear();
});

describe('useWizardState', () => {
  it('initial state has step=1 and no defaults (CEO Decisión 3=C)', () => {
    const { result } = renderHook(() => useWizardState({ skipRestore: true }));

    expect(result.current.state.step).toBe(1);
    expect(result.current.state.businessName).toBe('');
    expect(result.current.state.sucursales).toBeNull();
    expect(result.current.state.profesionales).toBeNull();
    expect(result.current.state.salasPorSucursal).toEqual([]);
    expect(result.current.state.planeaCrecer).toBe(false);
  });

  it('setStep changes the step', () => {
    const { result } = renderHook(() => useWizardState({ skipRestore: true }));

    act(() => result.current.setStep(2));
    expect(result.current.state.step).toBe(2);

    act(() => result.current.setStep(3));
    expect(result.current.state.step).toBe(3);
  });

  it('setField updates simple fields', () => {
    const { result } = renderHook(() => useWizardState({ skipRestore: true }));

    act(() => result.current.setField('businessName', 'Estudio Laura'));
    expect(result.current.state.businessName).toBe('Estudio Laura');

    act(() => result.current.setField('profesionales', 5));
    expect(result.current.state.profesionales).toBe(5);

    act(() => result.current.setField('planeaCrecer', true));
    expect(result.current.state.planeaCrecer).toBe(true);
  });

  it('setField("sucursales", N) resizes salasPorSucursal preserving prior values (Edge 5.1)', () => {
    const { result } = renderHook(() => useWizardState({ skipRestore: true }));

    // Set 3 sucursales con salas asignadas
    act(() => result.current.setField('sucursales', 3));
    act(() => result.current.setSalaForBranch(0, 4));
    act(() => result.current.setSalaForBranch(1, 2));
    act(() => result.current.setSalaForBranch(2, 5));
    expect(result.current.state.salasPorSucursal).toEqual([4, 2, 5]);

    // User retrocede y reduce a 2 sucursales — deben preservarse las 2 primeras
    act(() => result.current.setField('sucursales', 2));
    expect(result.current.state.salasPorSucursal).toEqual([4, 2]);

    // Y luego sube a 4 — preserva 4,2 y añade null para las nuevas
    act(() => result.current.setField('sucursales', 4));
    expect(result.current.state.salasPorSucursal).toEqual([4, 2, null, null]);
  });

  it('setSalaForBranch updates a specific branch index (Edge 5.9)', () => {
    const { result } = renderHook(() => useWizardState({ skipRestore: true }));

    act(() => result.current.setField('sucursales', 2));
    act(() => result.current.setSalaForBranch(1, 7));
    expect(result.current.state.salasPorSucursal[1]).toBe(7);
    expect(result.current.state.salasPorSucursal[0]).toBeNull();
  });

  it('isStep2Valid returns false until all fields are valid', () => {
    const { result } = renderHook(() => useWizardState({ skipRestore: true }));

    expect(result.current.isStep2Valid()).toBe(false);

    act(() => result.current.setField('sucursales', 1));
    expect(result.current.isStep2Valid()).toBe(false); // missing salas + profes

    act(() => result.current.setSalaForBranch(0, 1));
    expect(result.current.isStep2Valid()).toBe(false); // missing profes

    act(() => result.current.setField('profesionales', 2));
    expect(result.current.isStep2Valid()).toBe(true);
  });

  it('isStep2Valid returns false if any sala is null even with sucursales set', () => {
    const { result } = renderHook(() => useWizardState({ skipRestore: true }));

    act(() => result.current.setField('sucursales', 3));
    act(() => result.current.setField('profesionales', 5));
    act(() => result.current.setSalaForBranch(0, 2));
    act(() => result.current.setSalaForBranch(2, 4)); // skip idx 1

    expect(result.current.isStep2Valid()).toBe(false);
  });

  it('reset clears sessionStorage and restores initial state', () => {
    const { result } = renderHook(() => useWizardState({ skipRestore: true }));

    act(() => result.current.setField('businessName', 'Test'));
    act(() => result.current.setStep(2));
    expect(sessionStorage.getItem(STORAGE_KEY)).toBeTruthy();

    act(() => result.current.reset());
    expect(result.current.state.step).toBe(1);
    expect(result.current.state.businessName).toBe('');
    // Note: auto-save useEffect will re-persist the initialState, so storage is NOT empty,
    // but it now contains the freshly reset state (step=1, no businessName) — which is correct.
    const stored = JSON.parse(sessionStorage.getItem(STORAGE_KEY));
    expect(stored.step).toBe(1);
    expect(stored.businessName).toBe('');
    expect(stored.sucursales).toBeNull();
  });

  it('auto-save: every state change persists to sessionStorage', () => {
    const { result } = renderHook(() => useWizardState({ skipRestore: true }));

    act(() => result.current.setField('businessName', 'Café Sur'));

    const stored = JSON.parse(sessionStorage.getItem(STORAGE_KEY));
    expect(stored.businessName).toBe('Café Sur');
  });

  it('restore: re-mounted hook reads from sessionStorage (Edge 5.2)', () => {
    // Simulamos sessionStorage previo (user cerró tab y volvió)
    sessionStorage.setItem(
      STORAGE_KEY,
      JSON.stringify({
        step: 2,
        businessName: 'Salón María',
        sucursales: 1,
        salasPorSucursal: [2],
        profesionales: 3,
        planeaCrecer: false,
      })
    );

    const { result } = renderHook(() => useWizardState());

    expect(result.current.state.step).toBe(2);
    expect(result.current.state.businessName).toBe('Salón María');
    expect(result.current.state.sucursales).toBe(1);
    expect(result.current.state.salasPorSucursal).toEqual([2]);
    expect(result.current.state.profesionales).toBe(3);
  });

  it('restore: invalid sessionStorage shape falls back to initial', () => {
    sessionStorage.setItem(STORAGE_KEY, '{not valid json...');

    const { result } = renderHook(() => useWizardState());
    expect(result.current.state.step).toBe(1);
    expect(result.current.state.businessName).toBe('');
  });

  // ── Tests Fase D (Step 3-4 campos) ─────────────────────────────────────────

  it('initial state has selectedPlan null and billingCycle MONTHLY (Fase D defaults)', () => {
    const { result } = renderHook(() => useWizardState({ skipRestore: true }));

    expect(result.current.state.selectedPlan).toBeNull();
    expect(result.current.state.deducedPlan).toBeNull();
    expect(result.current.state.billingCycle).toBe('MONTHLY');
    expect(result.current.state.enterpriseRecommended).toBe(false);
    expect(result.current.state.companyId).toBeNull();
  });

  it("setField('selectedPlan', 'ASISTENTE') updates correctly", () => {
    const { result } = renderHook(() => useWizardState({ skipRestore: true }));

    act(() => result.current.setField('selectedPlan', 'ASISTENTE'));
    expect(result.current.state.selectedPlan).toBe('ASISTENTE');
  });

  it("setField('billingCycle', 'ANNUAL') updates correctly", () => {
    const { result } = renderHook(() => useWizardState({ skipRestore: true }));

    act(() => result.current.setField('billingCycle', 'ANNUAL'));
    expect(result.current.state.billingCycle).toBe('ANNUAL');
  });

  it("setField('deducedPlan', 'SECRETARIA') updates correctly", () => {
    const { result } = renderHook(() => useWizardState({ skipRestore: true }));

    act(() => result.current.setField('deducedPlan', 'SECRETARIA'));
    expect(result.current.state.deducedPlan).toBe('SECRETARIA');
  });

  it("setField('companyId', 'c123') updates correctly", () => {
    const { result } = renderHook(() => useWizardState({ skipRestore: true }));

    act(() => result.current.setField('companyId', 'c123'));
    expect(result.current.state.companyId).toBe('c123');
  });

  it('isStep3Valid returns false when selectedPlan is null', () => {
    const { result } = renderHook(() => useWizardState({ skipRestore: true }));

    expect(result.current.state.selectedPlan).toBeNull();
    expect(result.current.isStep3Valid()).toBe(false);
  });

  it('isStep3Valid returns true when selectedPlan is set', () => {
    const { result } = renderHook(() => useWizardState({ skipRestore: true }));

    act(() => result.current.setField('selectedPlan', 'OFICINA'));
    expect(result.current.isStep3Valid()).toBe(true);
  });

  it('isStep2Valid not broken by new Fase D fields', () => {
    const { result } = renderHook(() => useWizardState({ skipRestore: true }));

    // Con campos Fase D presentes, isStep2Valid sigue validando solo step 2
    act(() => result.current.setField('sucursales', 1));
    act(() => result.current.setSalaForBranch(0, 2));
    act(() => result.current.setField('profesionales', 3));
    act(() => result.current.setField('selectedPlan', 'ASISTENTE')); // no debe afectar step 2 validity

    expect(result.current.isStep2Valid()).toBe(true);
  });

  it('Fase D fields persist to sessionStorage and restore correctly', () => {
    const { result: r1 } = renderHook(() => useWizardState({ skipRestore: true }));

    act(() => r1.current.setField('selectedPlan', 'SECRETARIA'));
    act(() => r1.current.setField('billingCycle', 'ANNUAL'));
    act(() => r1.current.setField('enterpriseRecommended', true));
    act(() => r1.current.setField('companyId', 'company-xyz'));

    // Re-mount — should restore from sessionStorage
    const { result: r2 } = renderHook(() => useWizardState());
    expect(r2.current.state.selectedPlan).toBe('SECRETARIA');
    expect(r2.current.state.billingCycle).toBe('ANNUAL');
    expect(r2.current.state.enterpriseRecommended).toBe(true);
    expect(r2.current.state.companyId).toBe('company-xyz');
  });
});
