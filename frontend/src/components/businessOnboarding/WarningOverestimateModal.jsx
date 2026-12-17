import React, { useEffect, useRef } from 'react';
import { PLAN_CAPS } from '../../api/businessOnboardingAPI';

/**
 * WarningOverestimateModal — warning sutil cuando el usuario elige un plan mayor al que necesita.
 *
 * Q-D5-6=B: warning sutil, no bloqueo. La selección final del usuario siempre gana.
 *   Framing positivo "podrás sumar X más" — no negativo "estás pagando de más".
 *   INVESTIGATION_WIZARD sec 3.4: "NO mostrar 'ahorrás $X eligiendo plan menor' — eso te tira plata a la basura".
 *
 * Threshold 30%: si capacidad declarada cubre > 30% del plan elegido = encaje razonable, sin warning.
 *   Ej: 8 profes en SECRETARIA (10 max) = 80% → no warning. 1 profe en OFICINA = 1% → warning.
 *   Este threshold está centralizado en businessOnboardingAPI.js (OVERESTIMATE_THRESHOLD).
 *
 * Props:
 *   isOpen: boolean
 *   onClose: () => void
 *   onConfirmOverride: () => void — confirma la selección del usuario, cierra modal
 *   onRevertToRecommended: () => void — vuelve al plan deducido
 *   deducedPlan: string — plan que el algoritmo sugirió (ej: 'ASISTENTE')
 *   selectedPlan: string — plan que el usuario eligió (más caro, ej: 'OFICINA')
 *   extraCapacityLabel: string|null — ej: "podrás sumar hasta 97 profesionales más sin upgrade"
 */
const WarningOverestimateModal = ({
  isOpen,
  onClose,
  onConfirmOverride,
  onRevertToRecommended,
  deducedPlan,
  selectedPlan,
  extraCapacityLabel,
}) => {
  const backdropRef = useRef(null);
  const confirmBtnRef = useRef(null);

  // Focus trap + ESC
  useEffect(() => {
    if (!isOpen) return;
    confirmBtnRef.current?.focus();

    const handleKeyDown = (e) => {
      if (e.key === 'Escape') {
        onClose();
      }
    };
    document.addEventListener('keydown', handleKeyDown);
    return () => document.removeEventListener('keydown', handleKeyDown);
  }, [isOpen, onClose]);

  if (!isOpen) return null;

  const deducedCaps = PLAN_CAPS[deducedPlan];
  const selectedCaps = PLAN_CAPS[selectedPlan];

  const formatPrice = (price) =>
    price === Infinity || price == null ? '—' : `$${price.toLocaleString('es-AR')}`;

  const handleBackdropClick = (e) => {
    if (e.target === backdropRef.current) {
      onClose();
    }
  };

  // ── Styles ──────────────────────────────────────────────────────────────────
  const backdropStyle = {
    position: 'fixed',
    inset: 0,
    backgroundColor: 'rgba(0, 0, 0, 0.50)',
    display: 'flex',
    alignItems: 'center',
    justifyContent: 'center',
    zIndex: 1100,
    padding: '1rem',
  };

  const modalStyle = {
    backgroundColor: 'var(--color-surface)',
    borderRadius: 'var(--radius-md)',
    padding: '2rem',
    maxWidth: '500px',
    width: '100%',
    boxShadow: '0 8px 32px rgba(0,0,0,0.15)',
    position: 'relative',
  };

  const closeBtnStyle = {
    position: 'absolute',
    top: '1rem',
    right: '1rem',
    background: 'none',
    border: 'none',
    fontSize: '1.25rem',
    cursor: 'pointer',
    color: 'var(--color-text-secondary)',
    lineHeight: 1,
    padding: '0.25rem',
  };

  const titleStyle = {
    fontSize: 'var(--text-lg)',
    fontWeight: 'var(--font-semibold)',
    color: 'var(--color-text)',
    marginBottom: '1rem',
    marginTop: 0,
    paddingRight: '2rem',
  };

  const bodyStyle = {
    fontSize: 'var(--text-base)',
    color: 'var(--color-text-secondary)',
    lineHeight: 1.6,
    marginBottom: '0.75rem',
  };

  const growthLabelStyle = {
    fontSize: 'var(--text-base)',
    color: 'var(--color-text)',
    fontWeight: 'var(--font-medium)',
    backgroundColor: 'var(--color-info-bg, #e7f3fa)',
    border: '1px solid var(--color-info, #4a90c2)',
    borderRadius: 'var(--radius-sm)',
    padding: '0.75rem 1rem',
    marginBottom: '1.5rem',
  };

  const questionStyle = {
    fontSize: 'var(--text-sm)',
    color: 'var(--color-text)',
    fontWeight: 'var(--font-medium)',
    marginBottom: '1rem',
  };

  const ctaRowStyle = {
    display: 'grid',
    gridTemplateColumns: '1fr 1fr',
    gap: '0.75rem',
  };

  const ctaPrimaryStyle = {
    padding: '0.875rem 1rem',
    backgroundColor: 'var(--color-primary)',
    color: 'var(--color-text-inverse)',
    border: 'none',
    borderRadius: 'var(--radius-sm)',
    cursor: 'pointer',
    fontSize: 'var(--text-sm)',
    fontWeight: 'var(--font-medium)',
    textAlign: 'center',
    minHeight: '44px',
    transition: 'opacity 150ms ease-out',
  };

  const ctaSecondaryStyle = {
    padding: '0.875rem 1rem',
    backgroundColor: 'transparent',
    color: 'var(--color-text)',
    border: '1px solid var(--color-border-strong)',
    borderRadius: 'var(--radius-sm)',
    cursor: 'pointer',
    fontSize: 'var(--text-sm)',
    fontWeight: 'var(--font-medium)',
    textAlign: 'center',
    minHeight: '44px',
    transition: 'background-color 150ms ease-out',
  };

  return (
    <div
      ref={backdropRef}
      style={backdropStyle}
      onClick={handleBackdropClick}
      role="alertdialog"
      aria-modal="true"
      aria-labelledby="warning-modal-title"
    >
      <div style={modalStyle}>
        <button
          type="button"
          style={closeBtnStyle}
          onClick={onClose}
          aria-label="Cerrar"
        >
          ×
        </button>

        <h2 id="warning-modal-title" style={titleStyle}>
          Confirmá tu elección
        </h2>

        {/* Framing positivo: NO "estás pagando de más". SÍ "cuánto margen tenés para crecer".
            INVESTIGATION_WIZARD sec 3.4: "growth-friendly, no te equivocaste". Q-D5-6=B. */}
        <p style={bodyStyle}>
          Elegiste el plan{' '}
          <strong>{selectedCaps?.label ?? selectedPlan}</strong>{' '}
          ({formatPrice(selectedCaps?.priceMonthly)}/mes).{' '}
          Con tu configuración actual, el plan{' '}
          <strong>{deducedCaps?.label ?? deducedPlan}</strong>{' '}
          ({formatPrice(deducedCaps?.priceMonthly)}/mes) ya te cubriría.
        </p>

        {extraCapacityLabel && (
          <p style={growthLabelStyle}>
            Si elegís {selectedCaps?.label ?? selectedPlan},{' '}
            {extraCapacityLabel} — margen para crecer mucho.
          </p>
        )}

        <p style={questionStyle}>¿Cómo querés seguir?</p>

        <div style={ctaRowStyle}>
          {/* Q-D5-6=B: usuario puede confirmar libremente. El warning no impide la selección. */}
          <button
            ref={confirmBtnRef}
            type="button"
            style={ctaPrimaryStyle}
            onClick={onConfirmOverride}
          >
            Confirmar con {selectedCaps?.label ?? selectedPlan}
            <br />
            <span style={{ fontSize: 'var(--text-xs)', fontWeight: 'var(--font-normal)', opacity: 0.85 }}>
              {formatPrice(selectedCaps?.priceMonthly)}/mes →
            </span>
          </button>

          <button
            type="button"
            style={ctaSecondaryStyle}
            onClick={onRevertToRecommended}
          >
            Volver al plan recomendado
            <br />
            <span style={{ fontSize: 'var(--text-xs)', color: 'var(--color-text-secondary)', opacity: 0.85 }}>
              {deducedCaps?.label ?? deducedPlan} ({formatPrice(deducedCaps?.priceMonthly)}/mes)
            </span>
          </button>
        </div>
      </div>
    </div>
  );
};

export default WarningOverestimateModal;
