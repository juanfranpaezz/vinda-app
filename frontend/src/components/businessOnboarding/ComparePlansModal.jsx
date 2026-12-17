import React, { useEffect, useRef } from 'react';
import { PLAN_CAPS } from '../../api/businessOnboardingAPI';

/**
 * ComparePlansModal — tabla 4 columnas side-by-side para comparar planes.
 *
 * [UX-LOCK] Features iguales en todos los planes — Decisión Bloque A CEO 2026-04-27:
 *   V1.0 solo varía capacidad cuantitativa, no features cualitativas.
 *   Si V1.5 diferencia features por plan, actualizar esta tabla + UX-LOCK comment + CEO approval.
 *
 * Modal es escape hatch, no ruta principal — INVESTIGATION_WIZARD sec 3.5 + Mailchimp pattern:
 *   usuario que sabe qué quiere lo saltea. Usuario veterano lo usa para confirmar. No forzar.
 *
 * Mobile (<768px): overflow-x: auto en wrapper de tabla (scroll horizontal). Columna recomendada
 *   tiene borde primario 2px y badge "★ Recomendado para vos".
 *
 * Props:
 *   isOpen: boolean
 *   onClose: () => void
 *   recommendedPlan: string|null — columna con highlight (puede ser null si se abre desde Step 2)
 *   currentSelectedPlan: string|null
 *   billingCycle: 'MONTHLY'|'ANNUAL'
 *   onSelectPlan: (plan: string) => void — cierra modal + actualiza plan en wizard
 */
const ComparePlansModal = ({
  isOpen,
  onClose,
  recommendedPlan,
  currentSelectedPlan,
  billingCycle,
  onSelectPlan,
}) => {
  const backdropRef = useRef(null);
  const closeBtnRef = useRef(null);

  useEffect(() => {
    if (!isOpen) return;
    closeBtnRef.current?.focus();

    const handleKeyDown = (e) => {
      if (e.key === 'Escape') {
        onClose();
      }
    };
    document.addEventListener('keydown', handleKeyDown);
    return () => document.removeEventListener('keydown', handleKeyDown);
  }, [isOpen, onClose]);

  if (!isOpen) return null;

  const isAnnual = billingCycle === 'ANNUAL';

  // Capacidades legibles por plan (usadas en la tabla de comparación)
  const capacityRows = {
    ESENCIAL: { branches: '1 sucursal', rooms: '1 sala', professionals: '1 profesional' },
    ASISTENTE: { branches: '1 sucursal', rooms: '3 salas', professionals: '3 profesionales' },
    SECRETARIA: { branches: 'Hasta 3 sucursales', rooms: '5 salas/sucursal', professionals: '10 profesionales' },
    OFICINA: { branches: 'Ilimitado', rooms: '—', professionals: '—' },
  };

  const handleBackdropClick = (e) => {
    if (e.target === backdropRef.current) {
      onClose();
    }
  };

  const handleSelectPlan = (plan) => {
    onSelectPlan(plan);
    onClose();
  };

  // ── Styles ──────────────────────────────────────────────────────────────────
  const backdropStyle = {
    position: 'fixed',
    inset: 0,
    backgroundColor: 'rgba(0, 0, 0, 0.55)',
    display: 'flex',
    alignItems: 'center',
    justifyContent: 'center',
    zIndex: 1000,
    padding: '1rem',
  };

  const modalStyle = {
    backgroundColor: 'var(--color-surface)',
    borderRadius: 'var(--radius-md)',
    padding: '2rem',
    width: '100%',
    maxWidth: '900px',
    maxHeight: '90vh',
    overflowY: 'auto',
    boxShadow: '0 8px 32px rgba(0,0,0,0.18)',
    position: 'relative',
  };

  const headerStyle = {
    display: 'flex',
    justifyContent: 'space-between',
    alignItems: 'center',
    marginBottom: '1.5rem',
  };

  const titleStyle = {
    fontSize: 'var(--text-xl)',
    fontWeight: 'var(--font-semibold)',
    color: 'var(--color-text)',
    margin: 0,
  };

  const closeBtnStyle = {
    background: 'none',
    border: 'none',
    fontSize: '1.5rem',
    cursor: 'pointer',
    color: 'var(--color-text-secondary)',
    lineHeight: 1,
    padding: '0.25rem',
    minWidth: '44px',
    minHeight: '44px',
    display: 'flex',
    alignItems: 'center',
    justifyContent: 'center',
  };

  const tableWrapperStyle = {
    // Mobile: scroll horizontal para tabla de 4 columnas (E-24)
    overflowX: 'auto',
    marginBottom: '1.5rem',
  };

  const tableStyle = {
    width: '100%',
    minWidth: '560px',
    borderCollapse: 'collapse',
  };

  const getColHeaderStyle = (planKey) => ({
    padding: '1rem',
    textAlign: 'center',
    borderBottom: '2px solid',
    // Borde primario en la columna recomendada
    borderBottomColor: planKey === recommendedPlan
      ? 'var(--color-primary)'
      : 'var(--color-border)',
    backgroundColor: planKey === recommendedPlan
      ? 'var(--color-primary-subtle, rgba(var(--color-primary-rgb, 34,197,94), 0.07))'
      : 'transparent',
    // Borde lateral para columna recomendada
    borderLeft: planKey === recommendedPlan ? '2px solid var(--color-primary)' : 'none',
    borderRight: planKey === recommendedPlan ? '2px solid var(--color-primary)' : 'none',
    borderTop: planKey === recommendedPlan ? '2px solid var(--color-primary)' : 'none',
    borderRadius: planKey === recommendedPlan ? '4px 4px 0 0' : 0,
  });

  const planNameStyle = (planKey) => ({
    fontSize: 'var(--text-base)',
    fontWeight: 'var(--font-semibold)',
    color: planKey === recommendedPlan ? 'var(--color-primary)' : 'var(--color-text)',
    marginBottom: '0.25rem',
  });

  const badgeStyle = {
    display: 'inline-block',
    fontSize: 'var(--text-xs)',
    fontWeight: 'var(--font-medium)',
    color: 'var(--color-primary)',
    backgroundColor: 'var(--color-primary-subtle, rgba(34,197,94,0.10))',
    border: '1px solid var(--color-primary)',
    borderRadius: '12px',
    padding: '2px 8px',
    marginTop: '0.25rem',
    whiteSpace: 'nowrap',
  };

  const getRowCellStyle = (planKey, isLast = false) => ({
    padding: '0.75rem 1rem',
    textAlign: 'center',
    fontSize: 'var(--text-sm)',
    color: 'var(--color-text-secondary)',
    borderBottom: isLast ? 'none' : '1px solid var(--color-border)',
    backgroundColor: planKey === recommendedPlan
      ? 'var(--color-primary-subtle, rgba(34,197,94,0.04))'
      : 'transparent',
    borderLeft: planKey === recommendedPlan ? '2px solid var(--color-primary)' : 'none',
    borderRight: planKey === recommendedPlan ? '2px solid var(--color-primary)' : 'none',
  });

  const getCtaCellStyle = (planKey) => ({
    padding: '0.75rem 1rem',
    textAlign: 'center',
    backgroundColor: planKey === recommendedPlan
      ? 'var(--color-primary-subtle, rgba(34,197,94,0.04))'
      : 'transparent',
    borderLeft: planKey === recommendedPlan ? '2px solid var(--color-primary)' : 'none',
    borderRight: planKey === recommendedPlan ? '2px solid var(--color-primary)' : 'none',
    borderBottom: planKey === recommendedPlan ? '2px solid var(--color-primary)' : 'none',
    borderRadius: planKey === recommendedPlan ? '0 0 4px 4px' : 0,
  });

  const chooseBtnStyle = (planKey) => ({
    padding: '0.625rem 1rem',
    backgroundColor: planKey === recommendedPlan ? 'var(--color-primary)' : 'transparent',
    color: planKey === recommendedPlan ? 'var(--color-text-inverse)' : 'var(--color-text)',
    border: planKey === recommendedPlan ? 'none' : '1px solid var(--color-border-strong)',
    borderRadius: 'var(--radius-sm)',
    cursor: 'pointer',
    fontSize: 'var(--text-sm)',
    fontWeight: 'var(--font-medium)',
    whiteSpace: 'nowrap',
    minHeight: '44px',
    transition: 'opacity 150ms ease-out',
  });

  const backLinkStyle = {
    display: 'block',
    textAlign: 'center',
    background: 'none',
    border: 'none',
    color: 'var(--color-text-secondary)',
    cursor: 'pointer',
    fontSize: 'var(--text-sm)',
    textDecoration: 'underline',
    padding: '0.5rem',
  };

  const plans = ['ESENCIAL', 'ASISTENTE', 'SECRETARIA', 'OFICINA'];

  return (
    <div
      ref={backdropRef}
      style={backdropStyle}
      onClick={handleBackdropClick}
      role="dialog"
      aria-modal="true"
      aria-labelledby="compare-modal-title"
    >
      <div style={modalStyle}>
        <div style={headerStyle}>
          <h2 id="compare-modal-title" style={titleStyle}>
            Comparar planes
          </h2>
          <button
            ref={closeBtnRef}
            type="button"
            style={closeBtnStyle}
            onClick={onClose}
            aria-label="Cerrar comparador"
          >
            ×
          </button>
        </div>

        <div style={tableWrapperStyle}>
          <table style={tableStyle} role="table">
            <thead>
              <tr>
                {plans.map((planKey) => (
                  <th key={planKey} style={getColHeaderStyle(planKey)} scope="col">
                    <div style={planNameStyle(planKey)}>
                      {PLAN_CAPS[planKey].label.toUpperCase()}
                    </div>
                    {planKey === recommendedPlan && (
                      <span style={badgeStyle}>★ Recomendado para vos</span>
                    )}
                  </th>
                ))}
              </tr>
            </thead>

            <tbody>
              {/* Fila de precios */}
              <tr>
                {plans.map((planKey) => {
                  const caps = PLAN_CAPS[planKey];
                  const price = isAnnual ? caps.priceAnnual : caps.priceMonthly;
                  const alt = isAnnual ? caps.priceMonthly : caps.priceAnnual;
                  return (
                    <td key={planKey} style={getRowCellStyle(planKey)}>
                      <strong style={{ color: 'var(--color-text)', fontSize: 'var(--text-base)' }}>
                        ${price.toLocaleString('es-AR')}/mes
                      </strong>
                      <br />
                      <span style={{ fontSize: 'var(--text-xs)' }}>
                        ({isAnnual ? 'anual' : `$${alt.toLocaleString('es-AR')} anual`})
                      </span>
                    </td>
                  );
                })}
              </tr>

              {/* Fila de capacidades — sucursales */}
              <tr>
                {plans.map((planKey) => (
                  <td key={planKey} style={getRowCellStyle(planKey)}>
                    {capacityRows[planKey].branches}
                  </td>
                ))}
              </tr>

              {/* Fila de capacidades — salas */}
              <tr>
                {plans.map((planKey) => (
                  <td key={planKey} style={getRowCellStyle(planKey)}>
                    {capacityRows[planKey].rooms}
                  </td>
                ))}
              </tr>

              {/* Fila de capacidades — profesionales */}
              <tr>
                {plans.map((planKey) => (
                  <td key={planKey} style={getRowCellStyle(planKey)}>
                    {capacityRows[planKey].professionals}
                  </td>
                ))}
              </tr>

              {/* [UX-LOCK] Features iguales en todos los planes — Decisión Bloque A CEO 2026-04-27.
                  V1.0 no diferencia features cualitativas por plan. Si V1.5 diferencia, actualizar aquí. */}
              <tr>
                {plans.map((planKey) => (
                  <td key={planKey} style={getRowCellStyle(planKey)}>
                    <div style={{ textAlign: 'left', display: 'inline-block' }}>
                      <div>✓ Asistente IA por WhatsApp</div>
                      <div>✓ Recordatorios automáticos</div>
                      <div>✓ Membresías y fidelización</div>
                    </div>
                  </td>
                ))}
              </tr>

              {/* Fila de CTAs */}
              <tr>
                {plans.map((planKey) => (
                  <td key={planKey} style={getCtaCellStyle(planKey)}>
                    <button
                      type="button"
                      style={chooseBtnStyle(planKey)}
                      onClick={() => handleSelectPlan(planKey)}
                    >
                      {currentSelectedPlan === planKey && planKey !== recommendedPlan
                        ? '✓ Seleccionado'
                        : planKey === recommendedPlan
                        ? 'Elegir este plan ★'
                        : 'Elegir este plan'}
                    </button>
                  </td>
                ))}
              </tr>
            </tbody>
          </table>
        </div>

        <button type="button" style={backLinkStyle} onClick={onClose}>
          ← Volver al wizard sin cambiar
        </button>
      </div>
    </div>
  );
};

export default ComparePlansModal;
