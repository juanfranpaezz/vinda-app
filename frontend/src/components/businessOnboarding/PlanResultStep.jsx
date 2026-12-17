import React, { useState, useEffect, useCallback, useRef } from 'react';
import {
  PLAN_CAPS,
  computeTierLocally,
  isStrongOverestimate,
  buildExtraCapacityLabel,
  getTierPreview,
  validateDiscountCode,
} from '../../api/businessOnboardingAPI';
import EnterpriseModal from './EnterpriseModal';
import WarningOverestimateModal from './WarningOverestimateModal';
import ComparePlansModal from './ComparePlansModal';
// Design system Button — R-52: usar Button.jsx (NO button.tsx shadcn legacy — anti-pattern duplicado).
// Variants disponibles: primary / secondary / danger / outline.
import Button from '../ui/Button.jsx';

// [UX-LOCK] Precio aparece solo en Step 3, NO en vivo en Step 2 — INVESTIGATION_WIZARD sec 3.1:
//   live price activa "haggling mental" (Laura juega con números en vez de contestar la verdad
//   de su negocio). Cambiar solo con CEO approval.

// [UX-LOCK] Override dropdown debajo del CTA principal, no encima — Decisión D=B: deducción es la
//   propuesta principal, override es escape hatch. Jerarquía visual: CTA > override > comparar.

// Multi-tenant: este component NO hace fetch con companyId (usuario aún no tiene Company creada).
//   La Company se crea en el submit del wizard en Step 4 (CardOptionalStep → businessOnboardingAPI.submit).
//   R-04 aplica solo desde ese momento.

// isOverestimate threshold 70%: si capacidad real cubre < 70% del plan elegido → warning Q-D5-6=B.
//   Ejemplo: 1 profe elige OFICINA (100 profes capacity) → ratio 1/100 = 1% → strong overestimate.
//   Ejemplo: 8 profes elige SECRETARIA (10 profes capacity) → ratio 8/10 = 80% → encaje OK (no warning).

/**
 * PlanResultStep — Step 3 del business onboarding wizard.
 *
 * Calcula el tier localmente (computeTierLocally), muestra el plan recomendado,
 * permite override dropdown, toggle anual/mensual, y 3 CTAs (confirmar, comparar, cambiar).
 *
 * Maneja 3 sub-casos:
 *   A) isEnterprise=true → EnterpriseModal abierto por defecto (E-04)
 *   B) encaje exacto (frase 4.5) — capacidad usa > 70% del plan
 *   C) sobre-estimación growth-friendly (frase 4.6) — capacidad usa <= 70% pero > 30%
 *
 * Props:
 *   state: del hook useWizardState (sucursales, salasPorSucursal, profesionales, planeaCrecer,
 *          selectedPlan, deducedPlan, billingCycle, enterpriseRecommended)
 *   setField: callback (field, value) => void
 *   onConfirm: () => void — avanza a Step 4
 *   onBack: () => void — vuelve a Step 2
 */
const PlanResultStep = ({ state, setField, onConfirm, onBack }) => {
  // ── Estado local ────────────────────────────────────────────────────────────
  const [showCompareModal, setShowCompareModal] = useState(false);
  const [showEnterpriseModal, setShowEnterpriseModal] = useState(false);
  const [showWarningModal, setShowWarningModal] = useState(false);
  const [pendingOverridePlan, setPendingOverridePlan] = useState(null);
  // Backend cross-check notice (D-T10)
  const [backendNoticePlan, setBackendNoticePlan] = useState(null);
  const [tierError, setTierError] = useState(null);
  // Descuento (wizard-descuento 2026-05-17): estado local del input + resultado de validación
  const [discountInput, setDiscountInput] = useState(state.discountCode ?? '');
  const [discountLoading, setDiscountLoading] = useState(false);
  const [discountResult, setDiscountResult] = useState(
    // Si hay un descuento ya validado en el state del wizard (ej: user volvió de Step 4), mostrarlo
    state.discountApplied ? {
      applied: true,
      finalAmount: state.discountFinalAmount,
      discountAmount: state.discountAmount,
      originalAmount: null, // recalcular desde currentPrice
    } : null
  );
  const [discountError, setDiscountError] = useState(null);
  // Ref para evitar la llamada doble en StrictMode (similar al guard en CardOptionalStep)
  const discountCallRef = useRef(false);

  // ── Calcular tier al montar y cuando cambian las capacidades ─────────────
  useEffect(() => {
    let canceled = false;

    const { sucursales, salasPorSucursal, profesionales, planeaCrecer } = state;

    // Defensive (E-03): si sessionStorage tiene valores inválidos, redirigir a Step 2.
    let result;
    try {
      result = computeTierLocally(sucursales, salasPorSucursal, profesionales, planeaCrecer);
    } catch (err) {
      setTierError(err.message);
      return;
    }

    const { tier, isEnterprise } = result;

    // Guardar en state del hook (persiste en sessionStorage)
    setField('deducedPlan', tier);

    // Solo setear selectedPlan si el user no hizo override previo
    if (state.selectedPlan === null) {
      setField('selectedPlan', tier);
    }

    // Enterprise: abrir modal por defecto (E-04)
    if (isEnterprise && !state.enterpriseRecommended) {
      setShowEnterpriseModal(true);
    }

    // D-T10: cross-check con backend en background (opcional, silente si falla)
    getTierPreview({ sucursales, salasPorSucursal, profesionales, planeaCrecer })
      .then((res) => {
        if (canceled) return;
        if (res?.tier && res.tier !== tier) {
          // Backend sugiere tier diferente al calculado localmente → notice discreto
          setBackendNoticePlan(res.tier);
          // Actualizar el plan deducido con el del backend (más confiable)
          setField('deducedPlan', res.tier);
          if (state.selectedPlan === null || state.selectedPlan === tier) {
            setField('selectedPlan', res.tier);
          }
        }
      })
      .catch(() => {
        // Silenciar: backend puede no estar disponible en dev o si Fase A/B no está lista.
        // La UX sigue funcionando con el cálculo local.
      });

    return () => { canceled = true; };
    // Solo recalcular cuando cambien las capacidades (no billingCycle ni selectedPlan)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [
    state.sucursales,
    state.profesionales,
    state.planeaCrecer,
    // Stringify para comparación profunda del array sin depender de referencia
    // eslint-disable-next-line react-hooks/exhaustive-deps
    JSON.stringify(state.salasPorSucursal),
  ]);

  // ── Handlers ────────────────────────────────────────────────────────────────

  const handleBillingCycleToggle = (cycle) => {
    setField('billingCycle', cycle);
  };

  const handleOverrideChange = useCallback((e) => {
    const newPlan = e.target.value;
    const { profesionales } = state;
    const deduced = state.deducedPlan;

    // Detectar strong overestimate antes de aplicar el override (E-06, E-11)
    // isStrongOverestimate usa OVERESTIMATE_THRESHOLD (30%) de businessOnboardingAPI.js
    if (newPlan !== deduced && isStrongOverestimate(profesionales, newPlan, deduced)) {
      // Guardar el plan pendiente — el usuario debe confirmar en el modal primero
      setPendingOverridePlan(newPlan);
      setShowWarningModal(true);
      return;
    }

    // Override directo sin warning
    setField('selectedPlan', newPlan);
  }, [state, setField]);

  const handleWarningConfirm = () => {
    // User confirma override a pesar del warning → aplicar
    if (pendingOverridePlan) {
      setField('selectedPlan', pendingOverridePlan);
    }
    setShowWarningModal(false);
    setPendingOverridePlan(null);
  };

  const handleWarningRevert = () => {
    // User vuelve al plan deducido
    setField('selectedPlan', state.deducedPlan);
    setShowWarningModal(false);
    setPendingOverridePlan(null);
  };

  const handleEnterpriseChooseOficina = () => {
    setField('selectedPlan', 'OFICINA');
    setField('enterpriseRecommended', true);
    setShowEnterpriseModal(false);
  };

  const handleEnterpriseContactFirst = () => {
    // E-08: form de contacto. En V1.0, mostramos mensaje de fallback en el modal mismo.
    setField('enterpriseRecommended', true);
    setShowEnterpriseModal(false);
    // TODO Fase H: implementar POST /api/public/contact/enterprise-inquiry.
    // Por ahora, guardar en localStorage como leads manuales para el CEO.
    try {
      const existingLeads = JSON.parse(localStorage.getItem('vinda_enterprise_leads') || '[]');
      existingLeads.push({
        businessName: state.businessName,
        sucursales: state.sucursales,
        profesionales: state.profesionales,
        timestamp: new Date().toISOString(),
      });
      localStorage.setItem('vinda_enterprise_leads', JSON.stringify(existingLeads));
    } catch {
      // fail silent — localStorage puede estar deshabilitado
    }
    // El modal ya se cerró — mostrar un toast o mensaje en el body del step
    // En V1.0 redirigimos al usuario a un estado de "contacto registrado"
  };

  const handleSelectPlanFromModal = (plan) => {
    const { profesionales } = state;
    const deduced = state.deducedPlan;
    if (plan !== deduced && isStrongOverestimate(profesionales, plan, deduced)) {
      setPendingOverridePlan(plan);
      setShowWarningModal(true);
      return;
    }
    setField('selectedPlan', plan);
  };

  // ── Descuento handlers ───────────────────────────────────────────────────────

  const handleDiscountApply = useCallback(async () => {
    const code = discountInput.trim();
    if (!code || discountLoading) return;

    // Necesitamos selectedPlan y billingCycle resueltos para calcular el precio base
    // en el backend. Si no hay plan aún (muy improbable en Step 3), abortar.
    const planKey = state.selectedPlan;
    const cycle = state.billingCycle ?? 'MONTHLY';
    if (!planKey) return;

    setDiscountLoading(true);
    setDiscountError(null);
    setDiscountResult(null);
    discountCallRef.current = true;

    try {
      const result = await validateDiscountCode({ code, planKey, billingCycle: cycle });
      if (!discountCallRef.current) return; // StrictMode / component unmounted guard
      if (result.applied) {
        // Persistir en el wizard state para que CardOptionalStep lo pase al submit
        setField('discountCode', code);
        setField('discountApplied', true);
        setField('discountAmount', result.discountAmount);
        setField('discountFinalAmount', result.finalAmount);
        setDiscountResult(result);
      } else {
        // Código inválido / no aplica — limpiar descuento del wizard state
        setField('discountCode', null);
        setField('discountApplied', false);
        setField('discountAmount', null);
        setField('discountFinalAmount', null);
        setDiscountError(result.reason ?? 'El código no es válido para este plan.');
      }
    } catch (err) {
      if (!discountCallRef.current) return;
      // Si el backend devuelve 401, httpClient intenta refresh — si falla, 401 llega acá
      const status = err?.response?.status;
      if (status === 401) {
        setDiscountError('Tu sesión expiró. Volvé a iniciar sesión para continuar.');
      } else {
        setDiscountError('No pudimos verificar el código. Intentá de nuevo.');
      }
      setField('discountCode', null);
      setField('discountApplied', false);
    } finally {
      setDiscountLoading(false);
      discountCallRef.current = false;
    }
  }, [discountInput, discountLoading, state.selectedPlan, state.billingCycle, setField]);

  const handleDiscountClear = useCallback(() => {
    setDiscountInput('');
    setDiscountResult(null);
    setDiscountError(null);
    setField('discountCode', null);
    setField('discountApplied', false);
    setField('discountAmount', null);
    setField('discountFinalAmount', null);
  }, [setField]);

  // Si cambia el plan o el ciclo de facturación, invalidar el descuento ya aplicado
  // (porque el monto base cambió — el código puede no ser válido para el nuevo plan).
  useEffect(() => {
    if (state.discountApplied) {
      handleDiscountClear();
    }
    // Sólo re-run cuando cambia plan o ciclo, no cuando cambia discountApplied mismo
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [state.selectedPlan, state.billingCycle]);

  // ── Derivados ────────────────────────────────────────────────────────────────

  const selectedPlan = state.selectedPlan;
  const deducedPlan = state.deducedPlan;
  const billingCycle = state.billingCycle ?? 'MONTHLY';
  const isAnnual = billingCycle === 'ANNUAL';

  const selectedCaps = selectedPlan ? PLAN_CAPS[selectedPlan] : null;
  const deducedCaps = deducedPlan ? PLAN_CAPS[deducedPlan] : null;

  const currentPrice = selectedCaps
    ? (isAnnual ? selectedCaps.priceAnnual : selectedCaps.priceMonthly)
    : null;

  const formatPrice = (p) => p != null ? `$${p.toLocaleString('es-AR')}` : '—';

  // Copy condicional (frases 4.5 y 4.6 INVESTIGATION_WIZARD):
  // - encaje exacto si el user usa >= 70% de la capacidad del plan deducido
  // - sobre-estimación growth-friendly si usa < 70% (margen visible)
  const maxProfesionalesDeducido = deducedCaps?.maxProfessionals;
  const profesionales = state.profesionales ?? 0;
  const ratioUso = maxProfesionalesDeducido && maxProfesionalesDeducido !== Infinity
    ? profesionales / maxProfesionalesDeducido
    : 1;
  const isExactFit = ratioUso >= 0.70;

  // Build resumen de configuración legible para el sub-copy
  const buildConfigSummary = () => {
    const parts = [];
    if (state.sucursales != null) {
      parts.push(`${state.sucursales} ${state.sucursales === 1 ? 'sucursal' : 'sucursales'}`);
    }
    if (state.salasPorSucursal?.length > 1) {
      const salasStr = state.salasPorSucursal.join('+');
      const maxS = Math.max(...state.salasPorSucursal);
      parts.push(`${salasStr} salas (máx. ${maxS} por sucursal)`);
    } else if (state.salasPorSucursal?.[0]) {
      parts.push(`${state.salasPorSucursal[0]} ${state.salasPorSucursal[0] === 1 ? 'sala' : 'salas'}`);
    }
    if (state.profesionales != null) {
      parts.push(`${state.profesionales} ${state.profesionales === 1 ? 'profe.' : 'profes.'}`);
    }
    return parts.join(', ');
  };

  const configSummary = buildConfigSummary();

  // Growth margin para copy de sobre-estimación (frase 4.6)
  const buildMarginText = () => {
    if (!deducedCaps || !state.sucursales || !state.profesionales) return null;
    const parts = [];
    if (deducedCaps.maxProfessionals !== Infinity) {
      const extraProfes = deducedCaps.maxProfessionals - state.profesionales;
      if (extraProfes > 0) {
        parts.push(`sumar hasta ${extraProfes} ${extraProfes === 1 ? 'profesional' : 'profesionales'} más`);
      }
    }
    if (deducedCaps.maxBranches !== Infinity) {
      const extraSucursales = deducedCaps.maxBranches - state.sucursales;
      if (extraSucursales > 0) {
        parts.push(`${extraSucursales} sucursal${extraSucursales > 1 ? 'es' : ''} extra`);
      }
    }
    if (parts.length === 0) return null;
    return parts.join(' o ');
  };

  const marginText = buildMarginText();

  // Error de sessionStorage corrupta → redirigir a Step 2
  if (tierError) {
    return (
      <div style={{ textAlign: 'center', padding: '3rem 2rem' }}>
        <p style={{ color: 'var(--color-error, #dc2626)', marginBottom: '1rem' }}>
          Hubo un problema al procesar tu configuración. Por favor, revisá los datos.
        </p>
        <button type="button" onClick={onBack} style={btnSecondaryStyle}>
          ← Volver al paso 2
        </button>
      </div>
    );
  }

  // Loading state mientras computeTierLocally corre (en teoría instantáneo, pero por si acaso)
  if (!selectedPlan && !tierError) {
    return (
      <div style={{ textAlign: 'center', padding: '3rem 2rem', color: 'var(--color-text-secondary)' }}>
        Calculando tu plan recomendado...
      </div>
    );
  }

  // ── Styles ──────────────────────────────────────────────────────────────────

  const containerStyle = {
    maxWidth: '640px',
    margin: '0 auto',
  };

  const planCardStyle = {
    border: '2px solid var(--color-primary)',
    borderRadius: 'var(--radius-md)',
    padding: '2rem',
    marginBottom: '1.5rem',
    backgroundColor: 'var(--color-surface)',
  };

  const planTitleStyle = {
    fontSize: 'var(--text-xl)',
    fontWeight: 'var(--font-semibold)',
    color: 'var(--color-text)',
    textAlign: 'center',
    marginBottom: '0.25rem',
    marginTop: 0,
  };

  const planNameStyle = {
    fontSize: 'var(--text-3xl, 2rem)',
    fontWeight: 'var(--font-bold)',
    color: 'var(--color-primary)',
    textAlign: 'center',
    marginBottom: '1rem',
    marginTop: '0.25rem',
    textTransform: 'uppercase',
    letterSpacing: '1px',
  };

  const copyStyle = {
    fontSize: 'var(--text-base)',
    color: 'var(--color-text-secondary)',
    textAlign: 'center',
    marginBottom: '1.5rem',
    lineHeight: 1.6,
  };

  const toggleRowStyle = {
    display: 'flex',
    borderRadius: 'var(--radius-sm)',
    border: '1px solid var(--color-border)',
    overflow: 'hidden',
    marginBottom: '1.5rem',
  };

  const getToggleBtnStyle = (active) => ({
    flex: 1,
    padding: '0.75rem 1rem',
    backgroundColor: active ? 'var(--color-primary)' : 'transparent',
    color: active ? 'var(--color-text-inverse)' : 'var(--color-text)',
    border: 'none',
    cursor: 'pointer',
    fontSize: 'var(--text-sm)',
    fontWeight: active ? 'var(--font-medium)' : 'var(--font-normal)',
    textAlign: 'center',
    transition: 'background-color 150ms ease-out',
  });

  const priceStyle = {
    fontSize: 'var(--text-3xl, 2rem)',
    fontWeight: 'var(--font-bold)',
    color: 'var(--color-text)',
    textAlign: 'center',
    marginBottom: '1.5rem',
  };

  const featuresStyle = {
    listStyle: 'none',
    padding: 0,
    margin: '0 0 1.5rem 0',
  };

  const featureItemStyle = {
    padding: '0.5rem 0',
    fontSize: 'var(--text-sm)',
    color: 'var(--color-text)',
    display: 'flex',
    alignItems: 'center',
    gap: '0.5rem',
    borderBottom: '1px solid var(--color-border)',
  };

  const ctaPrimaryStyle = {
    display: 'block',
    width: '100%',
    padding: '1rem',
    backgroundColor: 'var(--color-primary)',
    color: 'var(--color-text-inverse)',
    border: 'none',
    borderRadius: 'var(--radius-sm)',
    cursor: 'pointer',
    fontSize: 'var(--text-base)',
    fontWeight: 'var(--font-semibold)',
    textAlign: 'center',
    marginBottom: '1.25rem',
    minHeight: '44px',
    transition: 'opacity 150ms ease-out',
  };

  const overrideRowStyle = {
    display: 'flex',
    alignItems: 'center',
    gap: '0.75rem',
    marginBottom: '1.25rem',
    justifyContent: 'center',
    flexWrap: 'wrap',
  };

  const overrideLabelStyle = {
    fontSize: 'var(--text-sm)',
    color: 'var(--color-text-secondary)',
    whiteSpace: 'nowrap',
  };

  const selectStyle = {
    padding: '0.5rem 0.75rem',
    border: '1px solid var(--color-border)',
    borderRadius: 'var(--radius-sm)',
    fontSize: 'var(--text-sm)',
    color: 'var(--color-text)',
    backgroundColor: 'var(--color-surface)',
    cursor: 'pointer',
    minHeight: '44px',
  };

  const secondaryActionsStyle = {
    display: 'flex',
    justifyContent: 'space-between',
    alignItems: 'center',
    gap: '1rem',
    marginBottom: '1.5rem',
    flexWrap: 'wrap',
  };

  // btnLinkStyle REMOVED 2026-05-09 (CLEANUP-DEAD-CODE-BTNLINK):
  // FIX-BUTTONS-ESTETICA migró los 2 botones a <Button variant="outline|secondary">.
  // El estilo quedó definido sin uso. Eliminado para mantener limpio el archivo.

  const disclaimerStyle = {
    fontSize: 'var(--text-xs)',
    color: 'var(--color-text-secondary)',
    textAlign: 'center',
    lineHeight: 1.5,
    borderTop: '1px solid var(--color-border)',
    paddingTop: '1rem',
    marginTop: '0.5rem',
  };

  const noticeStyle = {
    backgroundColor: 'var(--color-info-bg, #e7f3fa)',
    border: '1px solid var(--color-info, #4a90c2)',
    borderRadius: 'var(--radius-sm)',
    padding: '0.75rem 1rem',
    fontSize: 'var(--text-sm)',
    color: 'var(--color-text)',
    marginBottom: '1rem',
  };

  const allPlans = ['ESENCIAL', 'ASISTENTE', 'SECRETARIA', 'OFICINA'];

  return (
    <div style={containerStyle}>
      {/* D-T10: notice cuando backend sugiere un plan distinto al calculado localmente */}
      {backendNoticePlan && backendNoticePlan !== deducedPlan && (
        <div style={noticeStyle} role="status">
          El sistema detectó una configuración ligeramente distinta. Plan actualizado.
        </div>
      )}

      <div style={planCardStyle}>
        <p style={planTitleStyle}>Te recomendamos el plan</p>
        {/* Mostrar el plan seleccionado (puede diferir de deducido si hubo override) */}
        <p style={planNameStyle}>{selectedCaps?.label ?? selectedPlan}</p>

        {/* CEO 2026-05-09 LITERAL: bloque de copy contextual (frase 4.5/4.6 INVESTIGATION_WIZARD) eliminado.
            Reemplazado por chips resaltados con los límites del plan SELECCIONADO (selectedCaps).
            Se actualiza en tiempo real cuando el user cambia el dropdown (selectedCaps ← selectedPlan). */}
        {/* Scope V1.0 alpha-Laura: solo profesionales/salas/sucursales — NO clientes/turno/precio (esos
            están en el toggle billing + precio grande debajo). CEO aprobó este subset 2026-05-09. */}
        {selectedCaps && (
          <div style={{
            display: 'flex',
            gap: '0.75rem',
            justifyContent: 'center',
            flexWrap: 'wrap',
            marginBottom: '1.5rem',
          }}>
            {/* Chip profesionales */}
            <div style={{
              display: 'flex',
              flexDirection: 'column',
              alignItems: 'center',
              backgroundColor: 'var(--color-primary)',
              color: 'var(--color-text-inverse)',
              borderRadius: 'var(--radius-md)',
              padding: '0.75rem 1.25rem',
              minWidth: '90px',
            }}>
              <span style={{
                fontSize: 'var(--text-2xl, 1.5rem)',
                fontWeight: 'var(--font-bold)',
                lineHeight: 1,
              }}>
                {selectedCaps.maxProfessionals === Infinity ? '∞' : selectedCaps.maxProfessionals}
              </span>
              <span style={{
                fontSize: 'var(--text-xs)',
                marginTop: '0.25rem',
                opacity: 0.9,
                textAlign: 'center',
              }}>
                {selectedCaps.maxProfessionals === 1 ? 'profesional' : 'profesionales'}
              </span>
            </div>

            {/* Chip salas */}
            <div style={{
              display: 'flex',
              flexDirection: 'column',
              alignItems: 'center',
              backgroundColor: 'var(--color-primary)',
              color: 'var(--color-text-inverse)',
              borderRadius: 'var(--radius-md)',
              padding: '0.75rem 1.25rem',
              minWidth: '90px',
            }}>
              <span style={{
                fontSize: 'var(--text-2xl, 1.5rem)',
                fontWeight: 'var(--font-bold)',
                lineHeight: 1,
              }}>
                {selectedCaps.maxRoomsPerBranch === Infinity ? '∞' : selectedCaps.maxRoomsPerBranch}
              </span>
              <span style={{
                fontSize: 'var(--text-xs)',
                marginTop: '0.25rem',
                opacity: 0.9,
                textAlign: 'center',
              }}>
                {selectedCaps.maxRoomsPerBranch === 1 ? 'sala' : 'salas'}
              </span>
            </div>

            {/* Chip sucursales */}
            <div style={{
              display: 'flex',
              flexDirection: 'column',
              alignItems: 'center',
              backgroundColor: 'var(--color-primary)',
              color: 'var(--color-text-inverse)',
              borderRadius: 'var(--radius-md)',
              padding: '0.75rem 1.25rem',
              minWidth: '90px',
            }}>
              <span style={{
                fontSize: 'var(--text-2xl, 1.5rem)',
                fontWeight: 'var(--font-bold)',
                lineHeight: 1,
              }}>
                {selectedCaps.maxBranches === Infinity ? '∞' : selectedCaps.maxBranches}
              </span>
              <span style={{
                fontSize: 'var(--text-xs)',
                marginTop: '0.25rem',
                opacity: 0.9,
                textAlign: 'center',
              }}>
                {selectedCaps.maxBranches === 1 ? 'sucursal' : 'sucursales'}
              </span>
            </div>
          </div>
        )}

        {/* Toggle mensual/anual */}
        <div style={toggleRowStyle} role="group" aria-label="Ciclo de facturación">
          <button
            type="button"
            style={getToggleBtnStyle(billingCycle === 'MONTHLY')}
            onClick={() => handleBillingCycleToggle('MONTHLY')}
            aria-pressed={billingCycle === 'MONTHLY'}
          >
            {/* CEO 2026-05-08 (3.1): agregar "Primer mes gratis" como sub-label en Mensual */}
            Mensual — Primer mes gratis
            <br />
            <span style={{ fontSize: 'var(--text-xs)', opacity: 0.85 }}>
              {formatPrice(selectedCaps?.priceMonthly)}/mes
            </span>
          </button>
          <button
            type="button"
            style={getToggleBtnStyle(billingCycle === 'ANNUAL')}
            onClick={() => handleBillingCycleToggle('ANNUAL')}
            aria-pressed={billingCycle === 'ANNUAL'}
          >
            Anual (2 meses gratis)
            <br />
            <span style={{ fontSize: 'var(--text-xs)', opacity: 0.85 }}>
              {formatPrice(selectedCaps?.priceAnnual)}/mes
            </span>
          </button>
        </div>

        <p style={priceStyle}>
          {formatPrice(currentPrice)}<span style={{ fontSize: 'var(--text-base)', fontWeight: 'var(--font-normal)' }}>/mes</span>
        </p>

        {/* Features — iguales para todos los planes (Decisión Bloque A).
            CEO 2026-05-09: caps cuantitativos (sucursales/salas/profesionales) van aquí como ítem ✓
            del plan SELECCIONADO (selectedCaps, no deducedCaps) — se actualiza si el user hace override. */}
        <ul style={featuresStyle}>
          {[
            'Asistente IA por WhatsApp para atender mensajes',
            'Recordatorios automáticos a tus clientes',
            'Membresías y fidelización de clientes',
            'Soporte por mail en horario hábil',
          ].map((feature) => (
            <li key={feature} style={featureItemStyle}>
              <span style={{ color: 'var(--color-primary)', fontWeight: 'var(--font-semibold)' }}>✓</span>
              {feature}
            </li>
          ))}
          {/* CEO 2026-05-09 (literal): caps cuantitativos como ítem ✓ más de la lista — NO en <option> ni en párrafo suelto.
              Usa selectedCaps (plan activo) para que se actualice en tiempo real si el user cambia el dropdown.
              Infinity = "ilimitadas/ilimitados" (plan OFICINA). */}
          {selectedCaps && (
            <li style={featureItemStyle}>
              <span style={{ color: 'var(--color-primary)', fontWeight: 'var(--font-semibold)' }}>✓</span>
              Hasta{' '}
              {selectedCaps.maxBranches === Infinity ? 'ilimitadas' : selectedCaps.maxBranches}{' '}
              {selectedCaps.maxBranches === 1 ? 'sucursal' : 'sucursales'},{' '}
              {selectedCaps.maxRoomsPerBranch === Infinity ? 'ilimitadas' : selectedCaps.maxRoomsPerBranch}{' '}
              {selectedCaps.maxRoomsPerBranch === 1 ? 'sala' : 'salas'} y{' '}
              {selectedCaps.maxProfessionals === Infinity ? 'ilimitados' : selectedCaps.maxProfessionals}{' '}
              {selectedCaps.maxProfessionals === 1 ? 'profesional' : 'profesionales'}
            </li>
          )}
        </ul>

        {/* CTA principal — siempre muestra el selectedPlan actual (E-11: fuerza re-leer al cambiar override) */}
        {/* CEO 2026-05-08 (3.3): renombrar CTA a "CONFIRMAR" solo. El info de 30 días va en microcopy separado. */}
        <button type="button" style={ctaPrimaryStyle} onClick={onConfirm}>
          CONFIRMAR
        </button>

        {/* [UX-LOCK] Override dropdown DEBAJO del CTA principal — Decisión D=B.
            La deducción es la propuesta principal, el override es escape hatch.
            Jerarquía visual: CTA > override > comparar. No reordenar sin CEO approval. */}
        <div style={overrideRowStyle}>
          <label htmlFor="plan-override-select" style={overrideLabelStyle}>
            También podés elegir:
          </label>
          <select
            id="plan-override-select"
            value={selectedPlan ?? ''}
            onChange={handleOverrideChange}
            style={selectStyle}
          >
            {/* CEO 2026-05-09: caps cuantitativos van en la lista features con ✓, NO en <option>.
                <option> vuelve a formato plain: "Esencial — $9.900/mes" + "(Recomendado para vos)" */}
            {allPlans.map((planKey) => {
              const caps = PLAN_CAPS[planKey];
              const price = formatPrice(isAnnual ? caps.priceAnnual : caps.priceMonthly);
              const recommendedSuffix = planKey === deducedPlan ? ' (Recomendado para vos)' : '';
              return (
                <option key={planKey} value={planKey}>
                  {caps.label}{recommendedSuffix} — {price}/mes
                </option>
              );
            })}
          </select>
        </div>

        {/* CEO 2026-05-09: párrafo de caps removido — los caps van en la lista features con ✓ */}

        {/* CEO 2026-05-08 (3.4): swap orden botones secundarios (Volver izq, Comparar der).
            CEO 2026-05-09 (Issue #1 estética): migrar de btnLinkStyle (link subrayado) →
            design system Button.jsx — variant="outline" para Volver, variant="secondary"
            para Comparar. Consistente con R-52 Visual Completeness Gate. */}
        <div style={secondaryActionsStyle}>
          {/* R-52: variant="outline" = borde + fondo transparente — acción secundaria de navegación */}
          <Button variant="outline" onClick={onBack}>
            ← Volver
          </Button>
          {/* R-52: variant="secondary" = borde bordes-strong + fondo transparente — acción informacional */}
          <Button
            variant="secondary"
            onClick={() => setShowCompareModal(true)}
          >
            Comparar todos los planes
          </Button>
        </div>

        {/* ── Sección código de descuento (wizard-descuento 2026-05-17) ──────────
            [UX-LOCK] Posición DEBAJO del override dropdown y ENCIMA del disclaimer.
            Jerarquía: plan principal → override → descuento → disclaimer.
            El descuento es opcional y no debe competir visualmente con la CTA principal.
            No reordenar sin CEO approval. */}
        <div style={{
          borderTop: '1px solid var(--color-border)',
          paddingTop: '1.25rem',
          marginTop: '0.25rem',
          marginBottom: '1.25rem',
        }}>
          <p style={{
            fontSize: 'var(--text-sm)',
            color: 'var(--color-text-secondary)',
            marginBottom: '0.75rem',
            marginTop: 0,
          }}>
            ¿Tenés un código de descuento?
          </p>
          <div style={{
            display: 'flex',
            gap: '0.5rem',
            alignItems: 'stretch',
          }}>
            <input
              type="text"
              id="discount-code-input"
              value={discountInput}
              onChange={(e) => setDiscountInput(e.target.value.toUpperCase())}
              onKeyDown={(e) => { if (e.key === 'Enter') handleDiscountApply(); }}
              placeholder="CÓDIGO"
              disabled={discountLoading || !!discountResult?.applied}
              aria-label="Código de descuento"
              style={{
                flex: 1,
                padding: '0.625rem 0.75rem',
                border: '1px solid var(--color-border)',
                borderRadius: 'var(--radius-sm)',
                fontSize: 'var(--text-sm)',
                color: 'var(--color-text)',
                backgroundColor: discountResult?.applied ? 'var(--color-success-bg, #f0fdf4)' : 'var(--color-surface)',
                borderColor: discountResult?.applied ? 'var(--color-success, #16a34a)' : (discountError ? 'var(--color-error, #dc2626)' : 'var(--color-border)'),
                minHeight: '44px',
                textTransform: 'uppercase',
                letterSpacing: '1px',
              }}
            />
            {discountResult?.applied ? (
              // Código aplicado → mostrar botón Quitar
              <button
                type="button"
                onClick={handleDiscountClear}
                aria-label="Quitar código de descuento"
                style={{
                  padding: '0.625rem 1rem',
                  backgroundColor: 'transparent',
                  color: 'var(--color-text-secondary)',
                  border: '1px solid var(--color-border)',
                  borderRadius: 'var(--radius-sm)',
                  cursor: 'pointer',
                  fontSize: 'var(--text-sm)',
                  whiteSpace: 'nowrap',
                  minHeight: '44px',
                }}
              >
                Quitar
              </button>
            ) : (
              // Código no aplicado → mostrar botón Aplicar
              <button
                type="button"
                onClick={handleDiscountApply}
                disabled={!discountInput.trim() || discountLoading}
                aria-label="Aplicar código de descuento"
                style={{
                  padding: '0.625rem 1rem',
                  backgroundColor: discountInput.trim() && !discountLoading ? 'var(--color-primary)' : 'var(--color-border)',
                  color: discountInput.trim() && !discountLoading ? 'var(--color-text-inverse)' : 'var(--color-text-secondary)',
                  border: 'none',
                  borderRadius: 'var(--radius-sm)',
                  cursor: discountInput.trim() && !discountLoading ? 'pointer' : 'not-allowed',
                  fontSize: 'var(--text-sm)',
                  fontWeight: 'var(--font-medium)',
                  whiteSpace: 'nowrap',
                  minHeight: '44px',
                  opacity: discountInput.trim() && !discountLoading ? 1 : 0.6,
                  transition: 'background-color 150ms ease-out',
                }}
              >
                {discountLoading ? 'Verificando...' : 'Aplicar'}
              </button>
            )}
          </div>

          {/* Estado: descuento aplicado exitosamente */}
          {discountResult?.applied && (
            <div style={{
              marginTop: '0.75rem',
              padding: '0.75rem 1rem',
              backgroundColor: 'var(--color-success-bg, #f0fdf4)',
              border: '1px solid var(--color-success, #16a34a)',
              borderRadius: 'var(--radius-sm)',
              fontSize: 'var(--text-sm)',
            }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '0.5rem', flexWrap: 'wrap' }}>
                <span style={{ color: 'var(--color-success, #16a34a)', fontWeight: 'var(--font-semibold)' }}>
                  ✓ Descuento aplicado
                </span>
                <span style={{ color: 'var(--color-text-secondary)', textDecoration: 'line-through', fontSize: 'var(--text-xs)' }}>
                  ${discountResult.originalAmount?.toLocaleString('es-AR') ?? currentPrice?.toLocaleString('es-AR')}
                </span>
              </div>
              <div style={{ marginTop: '0.25rem' }}>
                <span style={{ color: 'var(--color-text)', fontWeight: 'var(--font-bold)', fontSize: 'var(--text-base)' }}>
                  ${discountResult.finalAmount?.toLocaleString('es-AR')}/mes
                </span>
                <span style={{ color: 'var(--color-success, #16a34a)', fontSize: 'var(--text-xs)', marginLeft: '0.5rem' }}>
                  (ahorrás ${discountResult.discountAmount?.toLocaleString('es-AR')})
                </span>
              </div>
            </div>
          )}

          {/* Estado: error al validar el código */}
          {discountError && !discountResult?.applied && (
            <p style={{
              marginTop: '0.5rem',
              fontSize: 'var(--text-xs)',
              color: 'var(--color-error, #dc2626)',
              marginBottom: 0,
            }}>
              {discountError}
            </p>
          )}
        </div>

        {/* [UX-LOCK] Disclaimer "No te pedimos tarjeta" — INVESTIGATION_WIZARD sec 0:
            trials sin tarjeta convierten 2x más a paga. Frase tranquilizadora clave.
            No sacar sin CEO approval. */}
        <p style={disclaimerStyle}>
          * No te pedimos tarjeta. Si no activás un pago en 30 días, tu cuenta queda
          en pausa pero no perdés nada.
        </p>
      </div>

      {/* Modales */}
      <EnterpriseModal
        isOpen={showEnterpriseModal}
        onClose={() => setShowEnterpriseModal(false)}
        onChooseOficina={handleEnterpriseChooseOficina}
        onContactFirst={handleEnterpriseContactFirst}
        businessCapacity={{
          sucursales: state.sucursales,
          profesionales: state.profesionales,
        }}
      />

      <WarningOverestimateModal
        isOpen={showWarningModal}
        onClose={() => {
          setShowWarningModal(false);
          setPendingOverridePlan(null);
        }}
        onConfirmOverride={handleWarningConfirm}
        onRevertToRecommended={handleWarningRevert}
        deducedPlan={deducedPlan}
        selectedPlan={pendingOverridePlan ?? selectedPlan}
        extraCapacityLabel={
          pendingOverridePlan
            ? buildExtraCapacityLabel(profesionales, pendingOverridePlan)
            : buildExtraCapacityLabel(profesionales, selectedPlan)
        }
      />

      <ComparePlansModal
        isOpen={showCompareModal}
        onClose={() => setShowCompareModal(false)}
        recommendedPlan={deducedPlan}
        currentSelectedPlan={selectedPlan}
        billingCycle={billingCycle}
        onSelectPlan={handleSelectPlanFromModal}
      />
    </div>
  );
};

// Estilo compartido para el error state (usado en el return early)
const btnSecondaryStyle = {
  padding: '0.75rem 1.5rem',
  backgroundColor: 'transparent',
  color: 'var(--color-text)',
  border: '1px solid var(--color-border-strong)',
  borderRadius: 'var(--radius-sm)',
  cursor: 'pointer',
  fontSize: 'var(--text-sm)',
};

export default PlanResultStep;
